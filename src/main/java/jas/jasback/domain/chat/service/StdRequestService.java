package jas.jasback.domain.chat.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.ntf.service.NtfService;
import jas.jasback.domain.chat.dao.StdDao;
import jas.jasback.domain.std.service.StdJsHistWriter;
import jas.jasback.domain.std.service.StdManageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 표준 신청 (UID_DST_CHT_003) · 승인 처리 (UID_DST_CHT_005)
 *
 * 신청 흐름 : 요청 해석 → 신청 초안 카드(DRAFT) → [초안 수정] → [일괄 신청] 접수(WAIT, 신청번호 발급)
 *            → 승인-처리 채널에 승인 요청 카드 → [전체 승인] / [건별 승인] / [반려] → 표준사전 반영
 * - 기존 표준단어 조합 · 도메인 · 중복/유사 검사는 표준사전 조회로, 신규 단어의 영문명 · 약어 · 설명은 jas-mcp AI 추천으로 만든다.
 * - 한글명은 이 프로젝트의 자체 표준 단어로 먼저 나누고, 남은 부분은 공통 표준 단어로 나눈다.
 *   공통 표준 단어는 AI 추천 없이 그대로 신청 항목에 넣는다. (승인되면 이 프로젝트의 자체 표준으로 등록)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StdRequestService {
    private static final Pattern ABBR_RULE = Pattern.compile("^[A-Z][A-Z0-9_]*$");
    private static final Pattern ABBR_TOKEN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]+$");
    private static final Pattern ABBR_IN_TEXT = Pattern.compile("\\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\\b");
    private static final Pattern HANGUL = Pattern.compile("[가-힣]+");
    private static final Pattern NATURAL_NAME = Pattern.compile("([가-힣\\s]+?)\\s*(?:컬럼|칼럼|단어|용어|항목|필드|속성)");
    /** 자연어 도메인 신청 : "날짜 도메인 신청해 주세요", "금액 도메인이 필요해요" */
    private static final Pattern NATURAL_DOMAIN = Pattern.compile("([가-힣\\s]+?)\\s*도메인\\s*(?:을|를|이|좀)?\\s*(?:신청|필요|추가|만들|등록)");
    /** /신청 바로 뒤 유형 : /신청 도메인 날짜, /신청 코드 성별코드 M:남자, F:여자 */
    private static final Pattern TYPE_PREFIX = Pattern.compile("^(단어|용어|도메인|코드)(?:\\s+|$)");
    private static final Map<String, String> TYPE_SE = Map.of("단어", "WORD", "용어", "TERM", "도메인", "DOMAIN", "코드", "CODE");
    private static final Pattern DATA_TYPE_TOKEN = Pattern.compile(
            "(?i)^(VARCHAR|CHAR|NUMERIC|DECIMAL|INTEGER|INT|BIGINT|SMALLINT|TIMESTAMP|DATE|TIME|TEXT|BOOLEAN)(\\(\\d+(,\\d+)?\\))?$");
    /** 코드값 : 코드명 (M:남자, F:여자 / M=남자 F=여자) */
    private static final Pattern CODE_PAIR = Pattern.compile(
            "([A-Za-z0-9_-]{1,50})\\s*[:=]\\s*(.+?)(?=\\s*(?:,|，|$|\\s+[A-Za-z0-9_-]{1,50}\\s*[:=]))");
    private static final int CODE_VL_MAX = 50;
    private static final Pattern PARTICLE_END = Pattern.compile(".*(에|을|를|이|가|은|는|의|로|와|과|쓸|할|될|한|된|용)$");
    private static final String[] CIRCLED = {"①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩"};
    private static final double SIMILAR_MIN_SCORE = 0.3;
    private static final Map<String, String> COMMON_SRC_NM = Map.of("MCEE", "기후부", "KECO", "환경공단", "MOIS", "행정안전부", "HWIS2", "2차");
    /** 공통 표준 단어를 그대로 가져온 신청 항목의 설명 머리말 (예: 공통 표준(행정안전부) 채택 · ...) */
    private static final String COMMON_ADOPTED_PREFIX = "공통 표준(";

    private final StdDao stdDao;
    private final ChatService chatService;
    private final RecommendClient recommendClient;
    private final NtfService ntfService;
    private final StdJsHistWriter histWriter;
    private final StdManageService stdManageService;     // 용어의 구성 단어 확인 (checkTerm)

    /* ═══════════════ 신청 초안 ═══════════════ */

    /**
     * 자연어 또는 /신청 명령을 해석해 신청 초안 카드를 만든다.
     * 예) "/신청 REG_DTTM 등록일시", "고객 등록일시 컬럼이 필요해요."
     */
    public void createDraft(BaseMap channel, String userId, Integer projectId, String text) {
        String channelId = (String) channel.get("channelId");
        ParsedRequest parsed = parse(text);

        if (parsed.koName().isEmpty()) {
            chatService.postBotCard(channelId, "신청할 한글 명칭을 알려주세요.", "HELP", new CardBuilder("신청 방법")
                    .row("/신청 [한글명]", "예) /신청 고객등록일시 (단어 · 용어 · 도메인 자동)")
                    .row("/신청 [영문약어] [한글명]", "예) /신청 REG_DTTM 등록일시")
                    .row("/신청 단어 [한글명]", "예) /신청 단어 탈퇴")
                    .row("/신청 용어 [한글명]", "예) /신청 용어 성명")
                    .row("/신청 도메인 [한글명] [약어] [타입]", "예) /신청 도메인 날짜 DATE VARCHAR(8)")
                    .row("/신청 코드 [용어명] [코드:코드명, ...]", "예) /신청 코드 성별코드 M:남자, F:여자")
                    .row("자연어", "예) 고객 등록일시 컬럼이 필요해요. / 날짜 도메인 신청해 주세요.")
                    .build());
            return;
        }

        DraftCount count = new DraftCount();
        List<BaseMap> items = "DOMAIN".equals(parsed.type())
                ? draftDomain(channelId, parsed, userId, projectId, count)
                : draftTerm(channelId, parsed, userId, projectId, count);
        if (items == null) {
            return;
        }

        // ④ 중복 · 유사 검사 (MCP 와 같은 pg_trgm 기준)
        for (BaseMap item : items) {
            checkDuplicateAndSimilar(item, projectId);
        }

        BaseMap req = new BaseMap()
                .set("channelId", channelId)
                .set("projectId", projectId)
                .set("reqUserId", userId)
                .set("reqCn", truncate(text, 2000));
        stdDao.insertReq(req);
        Object reqSn = req.get("reqSn");

        int itemSn = 1;
        for (BaseMap item : items) {
            stdDao.insertReqItem(item.set("reqSn", reqSn).set("itemSn", itemSn++));
        }

        boolean aiFailed = items.stream().anyMatch(i -> str(i.get("note")).startsWith("AI 추천 실패"));
        String message = String.format("요청을 해석해 %d건의 초안을 만들었습니다.", items.size())
                + (count.common > 0 ? String.format(" 공통 표준 단어 %d건은 그대로 가져왔습니다.", count.common) : "")
                + (count.llmCalled ? " MCP로 표준사전을 조회했습니다." : "")
                + (aiFailed ? " AI 추천에 실패한 항목은 [초안 수정]으로 직접 입력해 주세요." : "");
        BaseMap posted = chatService.postBotCard(channelId, message, "REQ_DRAFT",
                buildDraftCard(getReqOrThrow(reqSn), getItems(reqSn)));
        stdDao.updateReq(new BaseMap().set("reqSn", reqSn).set("draftMsgId", posted.get("msgId")));
    }

    /** 초안을 만들며 센 값 (안내 문구용) */
    private static class DraftCount {
        int common;
        boolean llmCalled;
    }

    /**
     * 도메인 단독 신청 : 도메인명 · 약어(분류어) · 데이터 타입 · 설명
     *   약어 : 직접 적은 약어 → 같은 이름의 표준단어(자체 → 공통) 약어 → AI 추천
     */
    private List<BaseMap> draftDomain(String channelId, ParsedRequest parsed, String userId, Integer projectId, DraftCount count) {
        String koName = parsed.koName();
        BaseMap registered = stdDao.getDomainByNm(new BaseMap().set("nm", koName).set("projectId", projectId));
        if (registered != null) {
            chatService.postBot(channelId, String.format("%s 이미 등록된 도메인입니다. (%s · %s)",
                    ChatService.topic(koName), registered.get("dmnAbbr"), str(registered.get("dataType"))));
            return null;
        }

        BaseMap item = newItem("DOMAIN", koName).set("dataType", parsed.dataType() == null ? "" : parsed.dataType());
        String abbr = parsed.abbrHint();
        if (abbr == null) {
            List<Segment> segments = splitByWords(koName, projectId);
            if (segments.size() == 1 && !segments.get(0).abbr.isEmpty()) {
                abbr = segments.get(0).abbr;
                if (segments.get(0).srcSe != null) {
                    count.common++;
                }
            } else {
                count.llmCalled = true;
                BaseMap recommend = recommendClient.recommend(koName, userId, projectId);
                if (RecommendClient.isOk(recommend)) {
                    Map<?, ?> rec = (Map<?, ?>) recommend.get("recommendation");
                    abbr = str(rec.get("abbr")).toUpperCase();
                    item.set("engNm", str(rec.get("enName"))).set("llmYn", "Y");
                } else {
                    item.set("note", "AI 추천 실패 · " + str(recommend.get("message")));
                }
            }
        }
        item.set("engAbbrNm", abbr == null ? "" : abbr);

        if (!str(item.get("engAbbrNm")).isEmpty()) {
            BaseMap duplicate = stdDao.getDomainByAbbr(new BaseMap().set("abbr", item.get("engAbbrNm")).set("projectId", projectId));
            if (duplicate != null) {
                item.set("note", "약어 중복 (기존: " + duplicate.get("dmnNm") + ")");
            }
        }
        return new ArrayList<>(List.of(item));
    }

    /**
     * 단어 · 용어 신청 (유형 생략 · 단어 · 용어 · 코드)
     *   코드 : 코드성 용어 + 코드값. 용어가 이미 있으면 용어는 재사용하고 코드값만 신청한다
     */
    private List<BaseMap> draftTerm(String channelId, ParsedRequest parsed, String userId, Integer projectId, DraftCount count) {
        String type = parsed.type();
        String koName = parsed.koName();
        String abbrHint = parsed.abbrHint();
        List<BaseMap> items = new ArrayList<>();

        if (!"WORD".equals(type)) {
            BaseMap registeredTerm = stdDao.getTermByNm(new BaseMap().set("nm", koName).set("projectId", projectId));
            if (registeredTerm != null && "CODE".equals(type)) {
                items.add(newItem("TERM", koName)
                        .set("engAbbrNm", str(registeredTerm.get("engAbbrNm")))
                        .set("dmnAbbr", str(registeredTerm.get("dmnAbbr")))
                        .set("newYn", "N"));
                addCodeItems(items, parsed.codes());
                return items;
            }
            if (registeredTerm != null) {
                chatService.postBot(channelId, String.format("%s 이미 등록된 표준용어입니다. (%s)", ChatService.topic(koName), registeredTerm.get("engAbbrNm")));
                return null;
            }
        }
        if ("AUTO".equals(type) || "WORD".equals(type)) {
            BaseMap registeredWord = stdDao.getWordByNm(new BaseMap().set("nm", koName).set("projectId", projectId));
            if (registeredWord != null) {
                chatService.postBot(channelId, String.format("%s 이미 등록된 표준단어입니다. (%s)", ChatService.topic(koName), registeredWord.get("engAbbrNm")));
                return null;
            }
        }

        List<Segment> segments = splitByWords(koName, projectId);
        if ("WORD".equals(type) && segments.size() != 1) {
            segments = List.of(Segment.unknown(koName));
        }
        boolean isTerm = "TERM".equals(type) || "CODE".equals(type) || ("AUTO".equals(type) && segments.size() >= 2);

        // ① 신규 단어 : 공통 표준 단어는 그대로, 나머지는 AI 추천 (jas-mcp → MCP 표준사전 조회 + LLM)
        for (Segment segment : segments) {
            if (segment.existing) {
                continue;
            }
            BaseMap item = newItem("WORD", segment.koNm);
            if (segment.srcSe != null) {
                String dc = COMMON_ADOPTED_PREFIX + COMMON_SRC_NM.getOrDefault(segment.srcSe, segment.srcSe) + ") 채택";
                item.set("engNm", segment.engNm)
                        .set("engAbbrNm", segment.abbr)
                        .set("itemDc", truncate(segment.wordDc.isEmpty() ? dc : dc + " · " + segment.wordDc, 1000));
                count.common++;
            } else {
                count.llmCalled = true;
                BaseMap recommend = recommendClient.recommend(segment.koNm, userId, projectId);
                if (RecommendClient.isOk(recommend)) {
                    Map<?, ?> rec = (Map<?, ?>) recommend.get("recommendation");
                    item.set("engNm", str(rec.get("enName")))
                            .set("engAbbrNm", str(rec.get("abbr")).toUpperCase())
                            .set("itemDc", truncate(str(rec.get("reason")), 1000))
                            .set("llmYn", "Y")
                            .set("basedOn", rec.get("basedOn") instanceof List<?> list
                                    ? list.stream().map(String::valueOf).collect(Collectors.joining(","))
                                    : null);
                } else {
                    item.set("note", "AI 추천 실패 · " + str(recommend.get("message")));
                }
            }
            if (!isTerm && abbrHint != null) {
                item.set("engAbbrNm", abbrHint);
            }
            segment.abbr = str(item.get("engAbbrNm"));
            segment.engNm = str(item.get("engNm"));
            items.add(item);
        }

        // ② 도메인 : 마지막 단어(분류어) 기준
        Segment last = segments.get(segments.size() - 1);
        BaseMap domain = last.abbr.isEmpty() ? null : stdDao.getDomainByAbbr(new BaseMap().set("abbr", last.abbr).set("projectId", projectId));
        if (domain == null) {
            domain = stdDao.getDomainBySuffix(new BaseMap().set("koNm", koName).set("projectId", projectId));
        }

        // ③ 용어 : 단어 조합
        if (isTerm) {
            boolean allAbbr = segments.stream().noneMatch(s -> s.abbr.isEmpty());
            String termAbbr = abbrHint != null ? abbrHint
                    : allAbbr ? segments.stream().map(s -> s.abbr).collect(Collectors.joining("_")) : "";
            String termDc = segments.stream().map(s -> s.koNm).collect(Collectors.joining("+"))
                    + (domain != null ? "(" + domain.get("dmnAbbr") + ")" : "");
            items.add(newItem("TERM", koName)
                    .set("engNm", segments.stream().map(s -> s.engNm).filter(s -> !s.isEmpty()).collect(Collectors.joining(" ")))
                    .set("engAbbrNm", termAbbr)
                    .set("dmnAbbr", domain != null ? str(domain.get("dmnAbbr")) : "")
                    .set("itemDc", termDc));

            if (domain != null) {
                items.add(newItem("DOMAIN", str(domain.get("dmnNm")))
                        .set("engAbbrNm", str(domain.get("dmnAbbr")))
                        .set("dataType", str(domain.get("dataType")))
                        .set("itemDc", str(domain.get("dmnDc")))
                        .set("newYn", "N"));
            } else {
                items.add(newItem("DOMAIN", last.koNm).set("note", "도메인 정보 입력 필요"));
            }
        }

        if ("CODE".equals(type)) {
            addCodeItems(items, parsed.codes());
        }
        return items;
    }

    /** 코드값 항목 : 코드명(KO_NM) · 코드값(ENG_ABBR_NM) · 설명. 적은 코드값이 없으면 빈 줄 하나 */
    private void addCodeItems(List<BaseMap> items, List<String[]> codes) {
        if (codes.isEmpty()) {
            items.add(newItem("CODE", ""));
            return;
        }
        for (String[] code : codes) {
            items.add(newItem("CODE", truncate(code[1], 200)).set("engAbbrNm", code[0]));
        }
    }

    /** [초안 수정] 저장 */
    @Transactional
    public BaseMap updateDraft(Object reqSn, List<?> editItems, String userId) {
        BaseMap req = lockReq(reqSn);
        checkOwner(req, userId);
        checkStatus(req, "DRAFT");

        Map<String, BaseMap> itemMap = new HashMap<>();
        int nextSn = 1;
        boolean codeReq = false;    // 코드 신청(코드값 항목이 있는 신청)에만 코드값 줄을 더할 수 있다
        for (BaseMap item : getItems(reqSn)) {
            itemMap.put(str(item.get("itemSn")), item);
            nextSn = Math.max(nextSn, Integer.parseInt(str(item.get("itemSn"))) + 1);
            codeReq |= "CODE".equals(item.get("itemSe"));
        }

        for (Object editItem : editItems == null ? List.of() : editItems) {
            if (!(editItem instanceof Map<?, ?> edit)) {
                continue;
            }
            String code = truncate(str(edit.get("engAbbrNm")), 100);
            BaseMap item = itemMap.get(str(edit.get("itemSn")));

            // 코드값 줄 추가 · 삭제 (코드 신청에서만)
            if (item == null) {
                if ("CODE".equals(edit.get("itemSe")) && codeReq && !"Y".equals(edit.get("deleteYn"))) {
                    stdDao.insertReqItem(newItem("CODE", truncate(str(edit.get("koNm")), 200))
                            .set("engAbbrNm", code)
                            .set("itemDc", truncate(str(edit.get("itemDc")), 1000))
                            .set("reqSn", reqSn)
                            .set("itemSn", nextSn++));
                }
                continue;
            }
            boolean isCode = "CODE".equals(item.get("itemSe"));
            if (isCode && "Y".equals(edit.get("deleteYn"))) {
                stdDao.deleteReqItem(new BaseMap().set("reqSn", reqSn).set("itemSn", item.get("itemSn")));
                continue;
            }
            stdDao.updateReqItem(new BaseMap()
                    .set("reqSn", reqSn)
                    .set("itemSn", item.get("itemSn"))
                    .set("koNm", str(edit.get("koNm")))
                    .set("engNm", str(edit.get("engNm")))
                    .set("engAbbrNm", isCode ? code : code.toUpperCase())
                    .set("dmnAbbr", str(edit.get("dmnAbbr")).toUpperCase())
                    .set("dataType", str(edit.get("dataType")).toUpperCase())
                    .set("itemDc", str(edit.get("itemDc"))));
        }
        stdDao.updateReq(new BaseMap().set("reqSn", reqSn).set("editYn", "Y"));

        req = getReqOrThrow(reqSn);
        List<BaseMap> items = getItems(reqSn);
        chatService.updateCard(req.get("draftMsgId"), buildDraftCard(req, items));
        return new BaseMap().set("req", req).set("items", items);
    }

    /** [취소] */
    @Transactional
    public BaseMap cancel(Object reqSn, String userId) {
        BaseMap req = lockReq(reqSn);
        checkOwner(req, userId);
        checkStatus(req, "DRAFT");

        stdDao.updateReq(new BaseMap().set("reqSn", reqSn).set("sttsCd", "CANCEL"));
        req = getReqOrThrow(reqSn);
        chatService.updateCard(req.get("draftMsgId"), buildDraftCard(req, getItems(reqSn)));
        return new BaseMap().set("sttsCd", "CANCEL");
    }

    /** [N건 일괄 신청] : 필수 항목 확인 후 신청번호 발급, 신청 프로젝트의 승인-처리 채널에 승인 요청 */
    @Transactional
    public BaseMap submit(Object reqSn, String userId) {
        BaseMap req = lockReq(reqSn);
        checkOwner(req, userId);
        checkStatus(req, "DRAFT");
        String channelId = (String) req.get("channelId");

        List<BaseMap> items = getItems(reqSn);
        fillTermDomain(reqSn, items);

        List<BaseMap> errors = validate(items, req.get("projectId"));
        if (!errors.isEmpty()) {
            CardBuilder card = new CardBuilder(String.format("확인 필요 (%d건)", errors.size()));
            for (BaseMap error : errors) {
                card.row(str(error.get("label")), str(error.get("message")), "danger");
            }
            card.button("초안 수정", "REQ_EDIT", "reqSn", reqSn, "owner", userId, "primary", true);
            chatService.postBotCard(channelId, "필수 항목이 비어 있거나 규칙에 맞지 않아 접수하지 못했습니다.", "REQ_CHECK", card.build());
            return new BaseMap().set("ok", false).set("errors", errors);
        }

        String reqNo = stdDao.getNextReqNo(new BaseMap());
        stdDao.updateReq(new BaseMap()
                .set("reqSn", reqSn)
                .set("reqNo", reqNo)
                .set("sttsCd", "WAIT")
                .set("submitYn", "Y"));
        req = getReqOrThrow(reqSn);
        chatService.updateCard(req.get("draftMsgId"), buildDraftCard(req, items));

        String mention = mention(req.get("projectId"));

        Object aprvMsgId = null;
        BaseMap aprvChannel = chatService.getChannelBySe("APPROVAL", req.get("projectId"));
        if (aprvChannel != null) {
            BaseMap aprvMsg = chatService.postBotCard((String) aprvChannel.get("channelId"),
                    ("승인 요청이 도착했습니다. " + mention).trim(), "APRV_REQ", buildApprovalCard(req, items));
            aprvMsgId = aprvMsg.get("msgId");
        }
        stdDao.updateReq(new BaseMap().set("reqSn", reqSn).set("aprvMsgId", aprvMsgId));
        req = getReqOrThrow(reqSn);
        notifyManagers(req, "승인 요청 " + reqNo,
                String.format("%s · %d건 (%s)", req.get("reqUserNm"), items.size(), itemNames(items)), userId);

        String message = ("Y".equals(req.get("editYn")) ? "초안 수정 반영 후 " : "") + items.size() + "건을 접수했습니다.";
        BaseMap done = chatService.postBotCard(channelId, message, "REQ_DONE", buildDoneCard(req, items));
        stdDao.updateReq(new BaseMap().set("reqSn", reqSn).set("doneMsgId", done.get("msgId")));

        return new BaseMap().set("ok", true).set("reqNo", reqNo);
    }

    /* ═══════════════ 승인 · 반려 ═══════════════ */

    /**
     * 승인. decisions 가 없으면 전체 승인.
     * decisions : [{itemSn, decision: APPROVE | REJECT, synonymYn: Y | N}]
     */
    @Transactional
    public BaseMap approve(Object reqSn, List<?> decisions, String userId) {
        BaseMap req = lockReq(reqSn);
        Object projectId = req.get("projectId");
        chatService.checkManager(userId, projectId);
        checkStatus(req, "WAIT");

        Map<String, Map<?, ?>> decisionMap = new HashMap<>();
        for (Object decision : decisions == null ? List.of() : decisions) {
            if (decision instanceof Map<?, ?> map) {
                decisionMap.put(str(map.get("itemSn")), map);
            }
        }

        // 신규 도메인 → 단어 → 용어 순으로 등록 (용어가 도메인을 참조)
        List<BaseMap> items = new ArrayList<>(getItems(reqSn));
        items.sort(Comparator.comparingInt(item -> seOrder(str(item.get("itemSe")))));

        Map<String, Integer> approvedBySe = new LinkedHashMap<>();
        List<String> rejectedNames = new ArrayList<>();
        List<String> synonyms = new ArrayList<>();
        List<String> registeredNames = new ArrayList<>();
        String codeTermId = null;   // 코드값을 붙일 용어 (이 신청의 용어 : 신규 등록 또는 재사용)
        String codeTermNm = "";

        for (BaseMap item : items) {
            String itemSe = str(item.get("itemSe"));
            Map<?, ?> decision = decisionMap.get(str(item.get("itemSn")));
            BaseMap result = new BaseMap().set("reqSn", reqSn).set("itemSn", item.get("itemSn")).set("stdId", null);

            if (decision != null && "REJECT".equals(decision.get("decision"))) {
                stdDao.updateReqItemResult(result.set("sttsCd", "REJECTED"));
                rejectedNames.add("CODE".equals(itemSe) ? codeLabel(item) : str(item.get("koNm")));
                continue;
            }

            if ("CODE".equals(itemSe)) {
                if (codeTermId == null) {
                    throw new IllegalStateException(String.format(
                            "코드값 %s 를 붙일 용어가 반려되어 등록할 수 없습니다. 코드값도 함께 반려해 주세요.", codeLabel(item)));
                }
                BaseMap code = new BaseMap()
                        .set("projectId", projectId)
                        .set("termId", codeTermId)
                        .set("codeVl", str(item.get("engAbbrNm")))
                        .set("codeNm", str(item.get("koNm")))
                        .set("codeDc", str(item.get("itemDc")))
                        .set("loginUserId", userId);
                if (stdDao.countCodeVal(code) > 0) {
                    throw new IllegalStateException(String.format(
                            "용어 %s 에 코드값 %s 가 그사이 이미 등록되었습니다. 이 항목을 반려하거나 신청을 반려한 뒤 다시 신청해 주세요.",
                            codeTermNm, item.get("engAbbrNm")));
                }
                stdDao.insertCodeVal(code);
                stdDao.updateReqItemResult(result.set("sttsCd", "APPROVED").set("stdId", codeTermId));
                approvedBySe.merge(itemSe, 1, Integer::sum);
                registeredNames.add("코드값 " + codeTermNm + " " + codeLabel(item));
                continue;
            }

            String stdId = null;
            if ("N".equals(item.get("newYn"))) {
                result.set("sttsCd", "REUSE");
                if ("TERM".equals(itemSe)) {
                    BaseMap term = stdDao.getTermByAbbr(new BaseMap().set("abbr", item.get("engAbbrNm")).set("projectId", projectId));
                    codeTermId = term == null ? null : str(term.get("termId"));
                    codeTermNm = str(item.get("koNm"));
                }
            } else {
                checkStillNew(item, projectId);
                stdId = registerStd(item, userId, projectId);
                histWriter.record(itemSe, stdId, "NEW",
                        StdJsHistWriter.reason("채팅 신청 승인 " + str(req.get("reqNo")), userId)
                                .set("reqSn", reqSn).set("reqItemSn", item.get("itemSn")));
                result.set("sttsCd", "APPROVED").set("stdId", stdId);
                registeredNames.add(seNm(itemSe) + " " + item.get("koNm") + "(" + str(item.get("engAbbrNm")) + ")");
                if ("TERM".equals(itemSe)) {
                    codeTermId = stdId;
                    codeTermNm = str(item.get("koNm"));
                }
            }
            stdDao.updateReqItemResult(result);
            approvedBySe.merge(itemSe, 1, Integer::sum);

            boolean synonymYn = decision != null && "Y".equals(str(decision.get("synonymYn")));
            if (synonymYn && stdId != null && !str(item.get("simNm")).isEmpty() && !"DOMAIN".equals(itemSe)) {
                stdDao.insertSynonym(new BaseMap()
                        .set("stdSe", itemSe)
                        .set("stdId", stdId)
                        .set("synNm", item.get("simNm"))
                        .set("synAbbr", item.get("simAbbr"))
                        .set("projectId", projectId)
                        .set("loginUserId", userId));
                synonyms.add(item.get("simNm") + " → " + item.get("koNm"));
            }
        }

        int approvedCnt = approvedBySe.values().stream().mapToInt(Integer::intValue).sum();
        if (!registeredNames.isEmpty()) {
            List<String> except = List.of(userId, str(req.get("reqUserId")));
            ntfService.notify(ntfService.getProjectUserIds(projectId), except, projectId, "STD_CHG",
                    String.format("표준 %d건 반영 (%s)", registeredNames.size(), str(req.get("reqNo"))),
                    String.join(", ", registeredNames), "/hist/ChgHist", null);
        }
        String sttsCd = rejectedNames.isEmpty() ? "APPROVED" : approvedCnt == 0 ? "REJECTED" : "PARTIAL";
        stdDao.updateReq(new BaseMap()
                .set("reqSn", reqSn)
                .set("sttsCd", sttsCd)
                .set("aprvrId", userId)
                .set("prcsYn", "Y"));

        CardBuilder resultCard = new CardBuilder("처리 결과");
        if (approvedCnt > 0) {
            resultCard.row("승인", approvedCnt + "건 (" + countText(approvedBySe) + ")", "ok");
        }
        if (!rejectedNames.isEmpty()) {
            resultCard.row("반려", rejectedNames.size() + "건 (" + String.join(", ", rejectedNames) + ")", "danger");
        }
        if (!synonyms.isEmpty()) {
            resultCard.row("동의어", String.join(", ", synonyms));
        }
        return finishProcess(reqSn, userId, "처리 결과를 반영했습니다.", resultCard);
    }

    /** 반려 (사유 필수) */
    @Transactional
    public BaseMap reject(Object reqSn, String reason, String userId) {
        BaseMap req = lockReq(reqSn);
        chatService.checkManager(userId, req.get("projectId"));
        checkStatus(req, "WAIT");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("반려 사유를 입력해 주세요.");
        }

        List<BaseMap> items = getItems(reqSn);
        for (BaseMap item : items) {
            stdDao.updateReqItemResult(new BaseMap()
                    .set("reqSn", reqSn)
                    .set("itemSn", item.get("itemSn"))
                    .set("sttsCd", "REJECTED")
                    .set("stdId", null));
        }
        stdDao.updateReq(new BaseMap()
                .set("reqSn", reqSn)
                .set("sttsCd", "REJECTED")
                .set("rjctRsn", reason.trim())
                .set("aprvrId", userId)
                .set("prcsYn", "Y"));

        CardBuilder resultCard = new CardBuilder("처리 결과")
                .row("반려", items.size() + "건", "danger")
                .row("사유", reason.trim());
        return finishProcess(reqSn, userId, "반려 처리했습니다.", resultCard);
    }

    /** 승인 · 반려 공통 마무리 : 카드 갱신, 처리 결과 카드, 신청 채널 알림 */
    private BaseMap finishProcess(Object reqSn, String userId, String message, CardBuilder resultCard) {
        BaseMap req = getReqOrThrow(reqSn);
        List<BaseMap> items = getItems(reqSn);
        chatService.updateCard(req.get("aprvMsgId"), buildApprovalCard(req, items));
        chatService.updateCard(req.get("doneMsgId"), buildDoneCard(req, items));

        resultCard.row("처리자", req.get("aprvrNm") + " · " + req.get("prcsDt"))
                .button("변경 이력 보기", "MOVE_MENU", "menuNm", "변경 이력 조회")
                .data("reqSn", reqSn);

        BaseMap aprvChannel = chatService.getChannelBySe("APPROVAL", req.get("projectId"));
        String aprvChannelId = aprvChannel != null ? (String) aprvChannel.get("channelId") : (String) req.get("channelId");
        chatService.postBotCard(aprvChannelId, message, "APRV_RESULT", resultCard.build());

        if (!aprvChannelId.equals(req.get("channelId"))) {
            String result = sttsNm(str(req.get("sttsCd")));
            String notice = String.format("%s 신청이 %s 처리되었습니다. (처리자 %s)", req.get("reqNo"), result, req.get("aprvrNm"))
                    + (req.get("rjctRsn") != null ? " 사유: " + req.get("rjctRsn") : "");
            chatService.postBot((String) req.get("channelId"), notice);
        }

        // 알림 : 처리 결과 (신청자)
        String sttsCd = str(req.get("sttsCd"));
        ntfService.notify(List.of(str(req.get("reqUserId"))), List.of(userId), req.get("projectId"),
                "REJECTED".equals(sttsCd) ? "REJECTED" : "APPROVED",
                String.format("%s 신청 %s", req.get("reqNo"), sttsNm(sttsCd)),
                "처리자 " + req.get("aprvrNm") + (req.get("rjctRsn") != null ? " · 사유 : " + req.get("rjctRsn") : ""),
                "/chat/ChatRoom", Map.of("channelId", str(req.get("channelId"))));
        return new BaseMap().set("reqNo", req.get("reqNo")).set("sttsCd", req.get("sttsCd"));
    }

    /**
     * 승인 직전 중복 재확인 : 제출한 뒤 다른 신청 승인 · 직접 등록 · 가져오기로 같은 약어(도메인은 이름도)가 생겼을 수 있다.
     * 그대로 넣으면 유니크 인덱스 오류로 승인 전체가 실패하므로, 어떤 항목이 겹치는지 알려 주고 멈춘다 (아무것도 반영하지 않음)
     */
    private void checkStillNew(BaseMap item, Object projectId) {
        String itemSe = str(item.get("itemSe"));
        String koNm = str(item.get("koNm"));
        String abbr = str(item.get("engAbbrNm"));
        if (histWriter.existsAbbr(itemSe, abbr, projectId)) {
            throw new IllegalStateException(String.format(
                    "%s %s(%s) 의 영문약어가 그사이 이미 등록되었습니다. 이 항목을 반려하거나 신청을 반려한 뒤 다시 신청해 주세요.",
                    seNm(itemSe), koNm, abbr));
        }
        if ("DOMAIN".equals(itemSe) && histWriter.existsDomainNm(koNm, projectId)) {
            throw new IllegalStateException(String.format(
                    "도메인명 %s 이(가) 그사이 이미 등록되었습니다. 이 항목을 반려하거나 신청을 반려한 뒤 다시 신청해 주세요.", koNm));
        }
        // 용어의 도메인 : 같은 신청의 신규 도메인은 앞에서 먼저 등록된다. 반려됐거나 그사이 지워졌으면 도메인 없는 용어가 생기므로 멈춘다
        if ("TERM".equals(itemSe) && stdDao.getDomainByAbbr(new BaseMap().set("abbr", item.get("dmnAbbr")).set("projectId", projectId)) == null) {
            throw new IllegalStateException(String.format(
                    "용어 %s 의 도메인 %s 을(를) 찾을 수 없습니다. 도메인을 반려했거나 그사이 삭제되었을 수 있습니다. 용어도 반려하거나 신청을 반려해 주세요.",
                    koNm, str(item.get("dmnAbbr"))));
        }
        // 용어의 구성 단어 : 같은 신청의 신규 단어도 앞에서 먼저 등록된다. 반려됐거나 그사이 지워졌으면 멈춘다
        if ("TERM".equals(itemSe)) {
            List<String> missing = missingWords(abbr, projectId);
            if (!missing.isEmpty()) {
                throw new IllegalStateException(String.format(
                        "용어 %s(%s) 의 구성 단어 %s 이(가) 표준단어에 없습니다. 단어를 반려했다면 용어도 함께 반려하거나 신청을 반려해 주세요.",
                        koNm, abbr, String.join(", ", missing)));
            }
        }
    }

    /** 용어 약어(_ 로 이은 단어 약어) 중 이 프로젝트 표준단어에 없는 것 */
    private List<String> missingWords(String termAbbr, Object projectId) {
        List<?> missing = (List<?>) stdManageService.checkTerm(termAbbr, null, Integer.valueOf(str(projectId))).get("missing");
        return missing.stream().map(String::valueOf).toList();
    }

    /** 승인된 항목을 신청 프로젝트의 표준사전에 등록하고 표준 ID 를 돌려준다. */
    private String registerStd(BaseMap item, String userId, Object projectId) {
        String itemSe = str(item.get("itemSe"));
        String koNm = str(item.get("koNm"));
        String abbr = str(item.get("engAbbrNm"));

        switch (itemSe) {
            case "DOMAIN" -> {
                String dmnId = stdDao.getNextDomainId(new BaseMap());
                String dataType = StdManageService.normalizeDataType(item.get("dataType"));
                Integer[] len = StdManageService.dataLenScale(dataType);   // 화면 표시명 '날짜(8)' 의 길이
                stdDao.insertDomain(new BaseMap()
                        .set("dmnId", dmnId)
                        .set("dmnNm", koNm)
                        .set("dmnAbbr", abbr)
                        .set("dataType", dataType)
                        .set("dataLen", len[0])
                        .set("dataScale", len[1])
                        .set("dmnDc", item.get("itemDc"))
                        .set("projectId", projectId)
                        .set("loginUserId", userId));
                return dmnId;
            }
            case "WORD" -> {
                String wordId = stdDao.getNextWordId(new BaseMap());
                stdDao.insertWord(new BaseMap()
                        .set("wordId", wordId)
                        .set("wordNm", koNm)
                        .set("engNm", str(item.get("engNm")).isEmpty() ? abbr : item.get("engNm"))
                        .set("engAbbrNm", abbr)
                        .set("wordDc", item.get("itemDc"))
                        .set("projectId", projectId)
                        .set("loginUserId", userId));
                return wordId;
            }
            case "TERM" -> {
                String termId = stdDao.getNextTermId(new BaseMap());
                stdDao.insertTerm(new BaseMap()
                        .set("termId", termId)
                        .set("termNm", koNm)
                        .set("engAbbrNm", abbr)
                        .set("dmnAbbr", item.get("dmnAbbr"))
                        .set("cmpsWordNm", stdManageService.checkTerm(abbr, null, Integer.valueOf(str(projectId))).get("cmpsWordNm"))
                        .set("termDc", item.get("itemDc"))
                        .set("projectId", projectId)
                        .set("loginUserId", userId));
                return termId;
            }
            default -> throw new IllegalStateException("알 수 없는 신청 유형입니다: " + itemSe);
        }
    }

    /* ═══════════════ 승인 대기 리마인드 ═══════════════ */

    /** 매일 09시 : 승인 대기 3일 · 7일 경과 건을 신청 프로젝트의 승인-처리 채널에 다시 알린다. */
    @Scheduled(cron = "0 0 9 * * *")
    public void remindWaitingRequests() {
        try {
            for (BaseMap target : stdDao.getRemindTargetList(new BaseMap())) {
                BaseMap aprvChannel = chatService.getChannelBySe("APPROVAL", target.get("projectId"));
                if (aprvChannel == null) {
                    continue;
                }
                int remindCnt = Integer.parseInt(str(target.get("remindCnt")));
                // 같은 시각에 다른 서버(배포 컨테이너 · 개발 PC)도 이 작업을 돌린다. 차례를 먼저 잡은 서버만 보낸다
                if (stdDao.claimRemind(new BaseMap().set("reqSn", target.get("reqSn")).set("remindCnt", remindCnt)) == 0) {
                    continue;
                }
                String mention = mention(target.get("projectId"));
                int days = remindCnt == 0 ? 3 : 7;
                BaseMap card = new CardBuilder(String.format("승인 대기 리마인드 (%d일 경과)", days))
                        .row("신청번호", str(target.get("reqNo")))
                        .row("신청자", str(target.get("reqUserNm")))
                        .row("신청일시", str(target.get("submitDt")))
                        .button("승인 요청 보기", "SCROLL_TO", "msgId", target.get("aprvMsgId"))
                        .build();
                chatService.postBotCard((String) aprvChannel.get("channelId"),
                        String.format("승인 대기 %d일이 지났습니다. %s", days, mention).trim(), "REMIND", card);
                notifyManagers(target, String.format("승인 대기 %d일 경과 %s", days, str(target.get("reqNo"))),
                        target.get("reqUserNm") + " · 신청 " + target.get("submitDt"), null);
            }
        } catch (Exception e) {
            log.error("[remind] 승인 대기 리마인드 실패", e);
        }
    }

    /* ═══════════════ 조회 ═══════════════ */

    /** 신청 상세 (초안 수정 · 건별 승인 팝업) : 신청자 본인이나 그 프로젝트의 표준관리자만 */
    public BaseMap getRequest(Object reqSn, String userId) {
        BaseMap req = getReqOrThrow(reqSn);
        if (!userId.equals(req.get("reqUserId")) && !chatService.isManager(userId, req.get("projectId"))) {
            throw new IllegalStateException("이 신청을 볼 수 있는 권한이 없습니다.");
        }
        return new BaseMap()
                .set("req", req)
                .set("items", getItems(reqSn));
    }

    public BaseMap getReqByNo(String reqNo) {
        return stdDao.getReqByNo(new BaseMap().set("reqNo", reqNo));
    }

    /* ═══════════════ 카드 ═══════════════ */

    private BaseMap buildDraftCard(BaseMap req, List<BaseMap> items) {
        Object reqSn = req.get("reqSn");
        Object owner = req.get("reqUserId");
        boolean llm = items.stream().anyMatch(i -> "Y".equals(i.get("llmYn")));
        CardBuilder card = new CardBuilder(String.format("신청 초안 (%s%d건)", llm ? "LLM 생성 · " : "", items.size()));

        for (int i = 0; i < items.size(); i++) {
            BaseMap item = items.get(i);
            String note = str(item.get("note"));
            String missing = missingText(item, items);
            String tone = !missing.isEmpty() || !note.isEmpty() ? "warn" : null;
            card.row(circled(i) + " " + seNm(str(item.get("itemSe"))),
                    itemSummary(item) + (note.isEmpty() ? "" : " · " + note) + (missing.isEmpty() ? "" : " · " + missing), tone);
        }
        card.row("중복·유사", similarSummary(items), similarTone(items));

        String sttsCd = str(req.get("sttsCd"));
        if ("DRAFT".equals(sttsCd)) {
            card.button("초안 수정", "REQ_EDIT", "reqSn", reqSn, "owner", owner)
                    .button(items.size() + "건 일괄 신청", "REQ_SUBMIT", "reqSn", reqSn, "owner", owner, "primary", true)
                    .button("취소", "REQ_CANCEL", "reqSn", reqSn, "owner", owner);
        } else if ("CANCEL".equals(sttsCd)) {
            card.status("신청이 취소되었습니다.", "muted");
        } else {
            card.status("접수 완료 · " + req.get("reqNo"), "ok");
        }
        return card.data("reqSn", reqSn).build();
    }

    private BaseMap buildDoneCard(BaseMap req, List<BaseMap> items) {
        String sttsCd = str(req.get("sttsCd"));
        String status = switch (sttsCd) {
            case "WAIT" -> "승인 대기 (승인자 " + approverText(req.get("projectId")) + ")";
            case "REJECTED" -> "반려 (처리자 " + req.get("aprvrNm") + ")";
            default -> sttsNm(sttsCd) + " (처리자 " + req.get("aprvrNm") + " · " + req.get("prcsDt") + ")";
        };
        String tone = switch (sttsCd) {
            case "WAIT" -> "warn";
            case "REJECTED" -> "danger";
            default -> "ok";
        };

        CardBuilder card = new CardBuilder("신청 접수 완료")
                .row("신청번호", req.get("reqNo") + " (묶음 " + items.size() + "건)")
                .row("대상 유형", countText(countBySe(items)))
                .row("상태", status, tone);
        if (req.get("rjctRsn") != null) {
            card.row("반려 사유", str(req.get("rjctRsn")), "danger");
        }

        BaseMap aprvChannel = chatService.getChannelBySe("APPROVAL", req.get("projectId"));
        if (aprvChannel != null) {
            card.button("승인 처리 채널로 이동", "MOVE_CHANNEL",
                    "channelId", aprvChannel.get("channelId"), "msgId", req.get("aprvMsgId"), "auth", "MANAGER");
        }
        return card.data("reqSn", req.get("reqSn")).build();
    }

    private BaseMap buildApprovalCard(BaseMap req, List<BaseMap> items) {
        Object reqSn = req.get("reqSn");
        long similarCnt = items.stream().filter(i -> !str(i.get("simNm")).isEmpty()).count();

        CardBuilder card = new CardBuilder(String.format("승인 요청 %s (%d건)", req.get("reqNo"), items.size()))
                .row("신청자", req.get("reqUserNm") + " · " + (req.get("projectNm") != null ? req.get("projectNm") : req.get("channelNm")))
                .row("대상", items.stream()
                        .map(i -> switch (str(i.get("itemSe"))) {
                            case "DOMAIN" -> str(i.get("engAbbrNm"));
                            case "CODE" -> codeLabel(i);
                            default -> str(i.get("koNm"));
                        })
                        .collect(Collectors.joining(" / ")))
                .row("검증", "중복 없음 · " + (similarCnt > 0 ? "유사 " + similarCnt + "건" : "유사 없음"),
                        similarCnt > 0 ? "warn" : "ok");

        String sttsCd = str(req.get("sttsCd"));
        if ("WAIT".equals(sttsCd)) {
            card.button("전체 승인", "APRV_ALL", "reqSn", reqSn, "auth", "MANAGER", "primary", true)
                    .button("건별 승인", "APRV_ITEMS", "reqSn", reqSn, "auth", "MANAGER")
                    .button("반려", "REJECT", "reqSn", reqSn, "auth", "MANAGER", "danger", true);
        } else {
            long approved = items.stream().filter(i -> !"REJECTED".equals(i.get("sttsCd"))).count();
            long rejected = items.size() - approved;
            card.status(String.format("%s · 승인 %d · 반려 %d (처리자 %s)", sttsNm(sttsCd), approved, rejected, req.get("aprvrNm")),
                    "REJECTED".equals(sttsCd) ? "danger" : "ok");
        }
        return card.data("reqSn", reqSn).data("reqNo", req.get("reqNo")).build();
    }

    private String itemSummary(BaseMap item) {
        String koNm = str(item.get("koNm"));
        String abbr = str(item.get("engAbbrNm"));
        String abbrText = abbr.isEmpty() ? "(약어 입력 필요)" : abbr;

        if ("DOMAIN".equals(item.get("itemSe"))) {
            return abbrText + " (" + koNm + ")" + (str(item.get("dataType")).isEmpty() ? "" : " " + item.get("dataType"))
                    + " · " + ("N".equals(item.get("newYn")) ? "재사용" : "신규");
        }
        if ("TERM".equals(item.get("itemSe"))) {
            return koNm + " / " + abbrText + ("N".equals(item.get("newYn")) ? " · 기존 용어" : "");
        }
        if ("CODE".equals(item.get("itemSe"))) {
            return codeLabel(item);
        }
        // AI 추천 이유도 '공통 표준(…' 으로 시작할 수 있어 AI 추천 여부를 먼저 본다
        boolean common = !"Y".equals(item.get("llmYn")) && str(item.get("itemDc")).startsWith(COMMON_ADOPTED_PREFIX);
        return koNm + " / " + abbrText + (common ? " · 공통 표준" : " · 신규");
    }

    private String similarSummary(List<BaseMap> items) {
        long duplicateCnt = items.stream().filter(i -> str(i.get("note")).contains("중복")).count();
        if (duplicateCnt > 0) {
            return "약어 중복 " + duplicateCnt + "건 · 초안 수정 필요";
        }
        List<BaseMap> similar = items.stream().filter(i -> !str(i.get("simNm")).isEmpty()).toList();
        if (similar.isEmpty()) {
            return "중복 없음";
        }
        BaseMap first = similar.get(0);
        return String.format("유사 %d건 (%s · %s)", similar.size(),
                str(first.get("simAbbr")).isEmpty() ? first.get("simNm") : first.get("simAbbr"),
                percent(first.get("simScore")));
    }

    private String similarTone(List<BaseMap> items) {
        if (items.stream().anyMatch(i -> str(i.get("note")).contains("중복"))) {
            return "danger";
        }
        return items.stream().anyMatch(i -> !str(i.get("simNm")).isEmpty()) ? "warn" : "ok";
    }

    /* ═══════════════ 검사 ═══════════════ */

    private void checkDuplicateAndSimilar(BaseMap item, Integer projectId) {
        String itemSe = str(item.get("itemSe"));
        String abbr = str(item.get("engAbbrNm"));
        if ("DOMAIN".equals(itemSe) || "CODE".equals(itemSe) || "N".equals(item.get("newYn"))) {
            return;
        }

        if (!abbr.isEmpty()) {
            BaseMap duplicate = "TERM".equals(itemSe)
                    ? stdDao.getTermByAbbr(new BaseMap().set("abbr", abbr).set("projectId", projectId))
                    : stdDao.getWordByAbbr(new BaseMap().set("abbr", abbr).set("projectId", projectId));
            if (duplicate != null) {
                String name = str(duplicate.get("TERM".equals(itemSe) ? "termNm" : "wordNm"));
                item.set("note", "약어 중복 (기존: " + name + ")");
            }
        }

        BaseMap param = new BaseMap()
                .set("nm", str(item.get("koNm")))
                .set("abbr", abbr)
                .set("minScore", SIMILAR_MIN_SCORE)
                .set("projectId", projectId);
        BaseMap similar = "TERM".equals(itemSe) ? stdDao.getSimilarTerm(param) : stdDao.getSimilarWord(param);
        if (similar != null) {
            item.set("simNm", similar.get("stdNm"))
                    .set("simAbbr", similar.get("engAbbrNm"))
                    .set("simScore", similar.get("score"));
        }
    }

    /** 용어의 도메인이 비어 있으면 같은 신청의 도메인 항목으로 채운다. */
    private void fillTermDomain(Object reqSn, List<BaseMap> items) {
        String domainAbbr = items.stream()
                .filter(i -> "DOMAIN".equals(i.get("itemSe")))
                .map(i -> str(i.get("engAbbrNm")))
                .filter(s -> !s.isEmpty())
                .findFirst().orElse("");
        if (domainAbbr.isEmpty()) {
            return;
        }
        for (BaseMap item : items) {
            if ("TERM".equals(item.get("itemSe")) && str(item.get("dmnAbbr")).isEmpty()) {
                item.set("dmnAbbr", domainAbbr);
                stdDao.updateReqItem(new BaseMap()
                        .set("reqSn", reqSn)
                        .set("itemSn", item.get("itemSn"))
                        .set("koNm", item.get("koNm"))
                        .set("engNm", item.get("engNm"))
                        .set("engAbbrNm", item.get("engAbbrNm"))
                        .set("dmnAbbr", domainAbbr)
                        .set("dataType", item.get("dataType"))
                        .set("itemDc", item.get("itemDc")));
            }
        }
    }

    /** 필수 항목 : 명칭 · 영문약어 · 도메인 · 설명 */
    private List<BaseMap> validate(List<BaseMap> items, Object projectId) {
        List<BaseMap> errors = new ArrayList<>();
        List<String> newDomainAbbrs = items.stream()
                .filter(i -> "DOMAIN".equals(i.get("itemSe")))
                .map(i -> str(i.get("engAbbrNm")).toUpperCase())
                .toList();
        List<String> newWordAbbrs = items.stream()
                .filter(i -> "WORD".equals(i.get("itemSe")))
                .map(i -> str(i.get("engAbbrNm")).toUpperCase())
                .toList();
        BaseMap codeTerm = items.stream().filter(i -> "TERM".equals(i.get("itemSe"))).findFirst().orElse(null);
        String codeTermId = null;
        if (codeTerm != null && "N".equals(codeTerm.get("newYn"))) {
            BaseMap term = stdDao.getTermByAbbr(new BaseMap().set("abbr", codeTerm.get("engAbbrNm")).set("projectId", projectId));
            codeTermId = term == null ? null : str(term.get("termId"));
        }
        List<String> codeVls = new ArrayList<>();

        for (int i = 0; i < items.size(); i++) {
            BaseMap item = items.get(i);
            String label = circled(i) + " " + seNm(str(item.get("itemSe")));
            String itemSe = str(item.get("itemSe"));
            String abbr = str(item.get("engAbbrNm"));
            boolean isNew = !"N".equals(item.get("newYn"));
            List<String> messages = new ArrayList<>();

            // 코드값 : 코드명 · 코드값 필수, 같은 신청 · 기존 코드값과 겹치지 않게
            if ("CODE".equals(itemSe)) {
                if (codeTerm == null) {
                    messages.add("코드값을 붙일 용어 없음");
                } else if (!isCodeTerm(codeTerm)) {
                    // 코드 관리 탭은 코드성 용어만 보여 준다 (CodeValPanel · getCodeTermList 와 같은 기준)
                    messages.add("용어 " + codeTerm.get("koNm") + " 이(가) 코드성 용어가 아님 (도메인 CD 또는 약어 _CD)");
                }
                if (str(item.get("koNm")).isEmpty()) {
                    messages.add("코드명 미입력");
                }
                if (abbr.isEmpty()) {
                    messages.add("코드값 미입력");
                } else if (abbr.length() > CODE_VL_MAX) {
                    messages.add("코드값 " + CODE_VL_MAX + "자 초과");
                } else if (codeVls.contains(abbr)) {
                    messages.add("코드값 " + abbr + " 중복");
                } else if (codeTermId != null && stdDao.countCodeVal(new BaseMap()
                        .set("projectId", projectId).set("termId", codeTermId).set("codeVl", abbr)) > 0) {
                    messages.add("코드값 " + abbr + " 이미 등록됨");
                }
                codeVls.add(abbr);
                if (!messages.isEmpty()) {
                    errors.add(new BaseMap().set("label", label).set("message", String.join(", ", messages)));
                }
                continue;
            }

            if (str(item.get("koNm")).isEmpty()) {
                messages.add("명칭 미입력");
            }
            if (abbr.isEmpty()) {
                messages.add("영문약어 미입력");
            } else if (!ABBR_RULE.matcher(abbr).matches()) {
                messages.add("영문약어 형식 오류 (대문자 · 숫자 · _)");
            }
            if (isNew && str(item.get("itemDc")).isEmpty()) {
                messages.add("설명 미입력");
            }
            if ("TERM".equals(itemSe)) {
                String dmnAbbr = str(item.get("dmnAbbr"));
                if (dmnAbbr.isEmpty()) {
                    messages.add("도메인 미입력");
                } else if (!newDomainAbbrs.contains(dmnAbbr.toUpperCase())
                        && stdDao.getDomainByAbbr(new BaseMap().set("abbr", dmnAbbr).set("projectId", projectId)) == null) {
                    messages.add("도메인 " + dmnAbbr + " 미등록");
                }
                // 구성 단어 : 용어 약어를 _ 로 나눈 단어가 표준단어에 있거나 이 신청에서 함께 신청한 단어여야 한다
                if (isNew && ABBR_RULE.matcher(abbr).matches()) {
                    List<String> missing = missingWords(abbr, projectId).stream()
                            .filter(part -> !newWordAbbrs.contains(part)).toList();
                    if (!missing.isEmpty()) {
                        messages.add("단어 " + String.join(", ", missing) + " 미등록 (단어도 함께 신청)");
                    }
                }
            }
            if ("DOMAIN".equals(itemSe) && isNew) {
                String dataType = StdManageService.normalizeDataType(item.get("dataType"));
                if (dataType.isEmpty()) {
                    messages.add("데이터 타입 미입력");
                } else if (!StdManageService.isValidDataType(dataType)) {
                    messages.add("데이터 타입 형식 오류 (예: VARCHAR(20), NUMERIC(15,2), TIMESTAMP)");
                }
                if (!str(item.get("koNm")).isEmpty()
                        && stdDao.getDomainByNm(new BaseMap().set("nm", item.get("koNm")).set("projectId", projectId)) != null) {
                    messages.add("도메인명 " + item.get("koNm") + " 이미 사용 중");
                }
            }

            if (isNew && !abbr.isEmpty()) {
                BaseMap param = new BaseMap().set("abbr", abbr).set("projectId", projectId);
                BaseMap duplicate = switch (itemSe) {
                    case "WORD" -> stdDao.getWordByAbbr(param);
                    case "TERM" -> stdDao.getTermByAbbr(param);
                    default -> stdDao.getDomainByAbbr(param);
                };
                if (duplicate != null) {
                    messages.add("약어 " + abbr + " 이미 사용 중");
                }
            }

            if (!messages.isEmpty()) {
                errors.add(new BaseMap().set("label", label).set("message", String.join(", ", messages)));
            }
        }
        return errors;
    }

    private void checkOwner(BaseMap req, String userId) {
        if (!userId.equals(req.get("reqUserId"))) {
            throw new IllegalStateException("신청자만 처리할 수 있습니다.");
        }
    }

    private void checkStatus(BaseMap req, String sttsCd) {
        if (!sttsCd.equals(req.get("sttsCd"))) {
            throw new IllegalStateException("이미 처리된 신청입니다. (현재 상태: " + sttsNm(str(req.get("sttsCd"))) + ")");
        }
    }

    /* ═══════════════ 요청 해석 ═══════════════ */

    /**
     * 신청 해석 결과
     *   type     : AUTO(유형 생략 : 글자 수로 단어 / 용어) · WORD · TERM · DOMAIN · CODE
     *   dataType : 도메인 데이터 타입 (VARCHAR(8) 등)
     *   codes    : 코드값 [코드값, 코드명]
     */
    record ParsedRequest(String type, String koName, String abbrHint, String dataType, List<String[]> codes) {
    }

    /** @return [한글명, 영문약어 힌트(없으면 null)] */
    static String[] parseRequest(String text) {
        ParsedRequest parsed = parse(text);
        return new String[]{parsed.koName(), parsed.abbrHint()};
    }

    static ParsedRequest parse(String text) {
        String value = text == null ? "" : text.trim();
        String type = "AUTO";
        String abbrHint = null;
        String dataType = null;
        List<String[]> codes = new ArrayList<>();
        StringBuilder koName = new StringBuilder();

        if (value.startsWith("/신청")) {
            String body = value.substring(3).trim();
            Matcher typeMatcher = TYPE_PREFIX.matcher(body);
            if (typeMatcher.find()) {
                type = TYPE_SE.get(typeMatcher.group(1));
                body = body.substring(typeMatcher.end()).trim();
            }
            if ("CODE".equals(type)) {
                Matcher pair = CODE_PAIR.matcher(body);
                int first = -1;
                while (pair.find()) {
                    if (first < 0) {
                        first = pair.start();
                    }
                    codes.add(new String[]{pair.group(1).trim(), pair.group(2).trim()});
                }
                if (first >= 0) {
                    body = body.substring(0, first).trim();
                }
            }
            for (String token : body.split("\\s+")) {
                if (token.isEmpty()) {
                    continue;
                }
                // 도메인 데이터 타입 : 괄호가 있거나 약어 다음에 오는 타입 이름 (DATE 하나만 적으면 약어로 본다)
                if ("DOMAIN".equals(type) && dataType == null && DATA_TYPE_TOKEN.matcher(token).matches()
                        && (abbrHint != null || token.contains("("))) {
                    dataType = token.toUpperCase();
                    continue;
                }
                if (abbrHint == null && ABBR_TOKEN.matcher(token).matches()) {
                    abbrHint = token.toUpperCase();
                    continue;
                }
                Matcher matcher = HANGUL.matcher(token);
                while (matcher.find()) {
                    koName.append(matcher.group());
                }
            }
        } else {
            Matcher matcher = NATURAL_NAME.matcher(value);
            Matcher domainMatcher = NATURAL_DOMAIN.matcher(value);
            if (matcher.find()) {
                koName.append(lastNounPhrase(matcher.group(1)));
            } else if (domainMatcher.find()) {
                type = "DOMAIN";
                koName.append(lastNounPhrase(domainMatcher.group(1)));
            } else if (value.replaceAll("\\s", "").matches("[가-힣]{1,15}")) {
                koName.append(value.replaceAll("\\s", ""));
            }
            Matcher abbrMatcher = ABBR_IN_TEXT.matcher(value);
            if (abbrMatcher.find()) {
                abbrHint = abbrMatcher.group();
            }
        }
        return new ParsedRequest(type, koName.toString(), abbrHint, dataType, codes);
    }

    /** "고객 관리 화면에 쓸 고객 등록일시" → "고객등록일시" (조사로 끝나는 어절 앞에서 멈춤, 최대 3어절) */
    private static String lastNounPhrase(String phrase) {
        String[] tokens = phrase.trim().split("\\s+");
        StringBuilder result = new StringBuilder();
        int count = 0;
        for (int i = tokens.length - 1; i >= 0 && count < 3; i--) {
            String token = tokens[i];
            if (token.isEmpty()) {
                continue;
            }
            if (count > 0 && (PARTICLE_END.matcher(token).matches() || result.length() + token.length() > 15)) {
                break;
            }
            result.insert(0, token);
            count++;
        }
        return result.toString();
    }

    /** 한글명을 기존 표준단어로 나눈다. (자체 표준 → 공통 표준 순, 각각 긴 단어 우선, 둘 다 없는 부분은 신규 단어) */
    private List<Segment> splitByWords(String koName, Integer projectId) {
        BaseMap param = new BaseMap().set("koNm", koName).set("projectId", projectId);
        return splitByWords(koName, stdDao.getWordListInName(param), () -> stdDao.getCommonWordListInName(param));
    }

    /**
     * 자체 표준 단어로 먼저 나누고, 남은 부분만 공통 표준 단어로 다시 나눈다.
     * 공통 표준 단어는 남은 부분이 있을 때만 조회한다. (출처당 수천 ~ 수만 건)
     */
    static List<Segment> splitByWords(String koName, List<BaseMap> jasWords, Supplier<List<BaseMap>> commonWords) {
        List<Segment> segments = new ArrayList<>();
        List<BaseMap> common = null;
        for (Segment segment : splitBy(koName, jasWords, true)) {
            if (segment.existing) {
                segments.add(segment);
                continue;
            }
            if (common == null) {
                common = commonWords.get();
            }
            segments.addAll(splitBy(segment.koNm, common, false));
        }
        return segments;
    }

    /** text 를 words(긴 단어 우선 정렬)로 나눈다. 맞는 단어가 없는 글자는 이어 붙여 신규 단어 하나로 둔다. */
    private static List<Segment> splitBy(String text, List<BaseMap> words, boolean jas) {
        List<Segment> segments = new ArrayList<>();
        StringBuilder unknown = new StringBuilder();

        int index = 0;
        while (index < text.length()) {
            BaseMap match = null;
            for (BaseMap word : words) {
                if (text.startsWith(str(word.get("wordNm")), index)) {
                    match = word;
                    break;
                }
            }
            if (match == null) {
                unknown.append(text.charAt(index++));
                continue;
            }
            if (!unknown.isEmpty()) {
                segments.add(Segment.unknown(unknown.toString()));
                unknown.setLength(0);
            }
            String wordNm = str(match.get("wordNm"));
            segments.add(new Segment(wordNm, str(match.get("engAbbrNm")).toUpperCase(), str(match.get("engNm")), jas,
                    jas ? null : str(match.get("srcSe")), jas ? "" : str(match.get("wordDc"))));
            index += wordNm.length();
        }
        if (!unknown.isEmpty()) {
            segments.add(Segment.unknown(unknown.toString()));
        }
        return segments;
    }

    static class Segment {
        final String koNm;
        /** 이 프로젝트의 자체 표준에 이미 있는 단어 (신청 항목을 만들지 않는다) */
        final boolean existing;
        /** 공통 표준 단어의 출처 (MCEE · KECO · MOIS · HWIS2). 자체 표준 · 신규 단어는 null */
        final String srcSe;
        final String wordDc;
        String abbr;
        String engNm;

        Segment(String koNm, String abbr, String engNm, boolean existing, String srcSe, String wordDc) {
            this.koNm = koNm;
            this.abbr = abbr;
            this.engNm = engNm;
            this.existing = existing;
            this.srcSe = srcSe;
            this.wordDc = wordDc;
        }

        static Segment unknown(String koNm) {
            return new Segment(koNm, "", "", false, null, "");
        }
    }

    /* ═══════════════ 공통 ═══════════════ */

    private BaseMap newItem(String itemSe, String koNm) {
        return new BaseMap()
                .set("itemSe", itemSe)
                .set("koNm", koNm)
                .set("engNm", "")
                .set("engAbbrNm", "")
                .set("dmnAbbr", "")
                .set("dataType", "")
                .set("itemDc", "")
                .set("newYn", "Y")
                .set("llmYn", "N")
                .set("basedOn", null)
                .set("simNm", null)
                .set("simAbbr", null)
                .set("simScore", null)
                .set("note", null);
    }

    /**
     * 상태를 바꾸는 처리(초안 수정 · 취소 · 제출 · 승인 · 반려) 첫머리 : 신청 행을 트랜잭션 끝까지 잠근 뒤 읽는다.
     * 두 사람이 같은 신청을 동시에 처리하면 나중 요청은 앞 요청이 끝날 때까지 기다렸다가
     * 바뀐 상태를 읽어 checkStatus 에서 "이미 처리된 신청입니다." 로 막힌다 (중복 등록 방지)
     */
    private BaseMap lockReq(Object reqSn) {
        stdDao.lockReq(new BaseMap().set("reqSn", reqSn));
        return getReqOrThrow(reqSn);
    }

    private BaseMap getReqOrThrow(Object reqSn) {
        BaseMap req = stdDao.getReq(new BaseMap().set("reqSn", reqSn));
        if (req == null) {
            throw new IllegalArgumentException("존재하지 않는 신청입니다.");
        }
        return req;
    }

    private List<BaseMap> getItems(Object reqSn) {
        return stdDao.getReqItemList(new BaseMap().set("reqSn", reqSn));
    }

    /** 신청 프로젝트의 표준관리자 멘션 (@이름 @이름) */
    /** 알림 : 승인 요청 (그 프로젝트의 표준관리자, 승인 채널로 이동) */
    private void notifyManagers(BaseMap req, String title, String content, String exceptUserId) {
        Object projectId = req.get("projectId");
        BaseMap aprvChannel = chatService.getChannelBySe("APPROVAL", projectId);
        List<String> managers = chatService.getManagerList(projectId).stream().map(m -> str(m.get("userId"))).toList();
        ntfService.notify(managers, exceptUserId == null ? null : List.of(exceptUserId), projectId, "APRV_REQ", title, content,
                "/chat/ChatRoom", aprvChannel == null ? null : Map.of("channelId", str(aprvChannel.get("channelId"))));
    }

    private static String itemNames(List<BaseMap> items) {
        return items.stream().map(i -> str(i.get("koNm"))).collect(Collectors.joining(", "));
    }

    private String mention(Object projectId) {
        return chatService.getManagerList(projectId).stream()
                .map(m -> "@" + m.get("userNm"))
                .collect(Collectors.joining(" "));
    }

    private String approverText(Object projectId) {
        List<BaseMap> managers = chatService.getManagerList(projectId);
        if (managers.isEmpty()) {
            return "미지정";
        }
        return managers.get(0).get("userNm") + (managers.size() > 1 ? " 외 " + (managers.size() - 1) + "명" : "");
    }

    private static Map<String, Integer> countBySe(List<BaseMap> items) {
        Map<String, Integer> count = new LinkedHashMap<>();
        for (BaseMap item : items) {
            count.merge(str(item.get("itemSe")), 1, Integer::sum);
        }
        return count;
    }

    private static String countText(Map<String, Integer> countBySe) {
        List<String> parts = new ArrayList<>();
        for (String itemSe : List.of("WORD", "TERM", "DOMAIN", "CODE")) {
            if (countBySe.containsKey(itemSe)) {
                parts.add(shortSeNm(itemSe) + " " + countBySe.get(itemSe));
            }
        }
        return String.join(" · ", parts);
    }

    private static int seOrder(String itemSe) {
        return switch (itemSe) {
            case "DOMAIN" -> 0;
            case "WORD" -> 1;
            case "TERM" -> 2;
            default -> 3;   // 코드값은 용어가 정해진 뒤
        };
    }

    static String seNm(String itemSe) {
        return switch (itemSe) {
            case "WORD" -> "표준단어";
            case "TERM" -> "표준용어";
            case "DOMAIN" -> "도메인";
            case "CODE" -> "코드값";
            default -> itemSe;
        };
    }

    private static String shortSeNm(String itemSe) {
        return switch (itemSe) {
            case "WORD" -> "단어";
            case "TERM" -> "용어";
            case "DOMAIN" -> "도메인";
            case "CODE" -> "코드값";
            default -> itemSe;
        };
    }

    /**
     * 초안 카드에 붙이는 "OO 입력 필요" : 저장된 값에서 매번 계산한다 (초안 수정 저장 때 NOTE 가 지워져도 남도록)
     * 기준은 jas-front chat-util.js missingFields 와 같다. 약어 형식 · 중복은 접수 때 validate 가 본다
     */
    private static String missingText(BaseMap item, List<BaseMap> items) {
        String itemSe = str(item.get("itemSe"));
        boolean isNew = !"N".equals(item.get("newYn"));
        // 영문약어 · 코드값 · 코드명이 비면 요약(itemSummary · codeLabel)에 이미 "(… 입력 필요)"로 나온다
        List<String> fields = new ArrayList<>();
        if (!"CODE".equals(itemSe)) {
            if ("TERM".equals(itemSe) && str(item.get("dmnAbbr")).isEmpty()
                    && items.stream().noneMatch(i -> "DOMAIN".equals(i.get("itemSe")) && !str(i.get("engAbbrNm")).isEmpty())) {
                fields.add("도메인");
            }
            if ("DOMAIN".equals(itemSe) && isNew && str(item.get("dataType")).isEmpty()) {
                fields.add("데이터 타입");
            }
            if (isNew && str(item.get("itemDc")).isEmpty()) {
                fields.add("설명");
            }
        }
        return fields.isEmpty() ? "" : String.join(" · ", fields) + " 입력 필요";
    }

    /** 코드성 용어 : 도메인 분류어가 CD 이거나 영문약어가 _CD 로 끝남 */
    private static boolean isCodeTerm(BaseMap term) {
        return "CD".equalsIgnoreCase(str(term.get("dmnAbbr"))) || str(term.get("engAbbrNm")).toUpperCase().endsWith("_CD");
    }

    /** 코드값 표시 : M : 남자 */
    private static String codeLabel(BaseMap item) {
        String code = str(item.get("engAbbrNm"));
        String name = str(item.get("koNm"));
        if (code.isEmpty()) {
            return "(코드값 입력 필요)" + (name.isEmpty() ? "" : " " + name);
        }
        return code + " : " + (name.isEmpty() ? "(코드명 입력 필요)" : name);
    }

    static String sttsNm(String sttsCd) {
        return switch (sttsCd) {
            case "DRAFT" -> "초안";
            case "WAIT" -> "승인 대기";
            case "APPROVED" -> "승인";
            case "PARTIAL" -> "부분 승인";
            case "REJECTED" -> "반려";
            case "CANCEL" -> "취소";
            default -> sttsCd;
        };
    }

    private static String circled(int index) {
        return index < CIRCLED.length ? CIRCLED[index] : "(" + (index + 1) + ")";
    }

    private static String percent(Object score) {
        if (score == null) {
            return "";
        }
        BigDecimal value = new BigDecimal(score.toString());
        return value.multiply(BigDecimal.valueOf(100)).setScale(0, java.math.RoundingMode.HALF_UP) + "%";
    }

    static String str(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static String truncate(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
