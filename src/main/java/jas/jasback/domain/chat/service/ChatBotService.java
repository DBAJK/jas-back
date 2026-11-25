package jas.jasback.domain.chat.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.dao.StdDao;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static jas.jasback.domain.chat.service.StdRequestService.str;

/**
 * 표준봇 : 사용자 메시지를 해석해 응답한다. (메시지 저장 후 비동기 실행)
 *
 * 명령 (모든 채널) : /조회, /신청, /검증, /승인, /반려, /도움말
 * 자연어 (채널 유형별)
 *   DM(표준봇) : 컬럼명이 있으면 검증, 신청 표현이 있으면 신청, 그 밖에는 조회
 *   GENERAL(협의) : 표준 여부 확인
 *   APPROVAL : 응답하지 않음 (카드 버튼 · /승인 · /반려만)
 * 조회 · 신청 · 검증은 상단에서 선택한 프로젝트(projectId)의 표준사전 기준이다. 승인 · 반려는 신청 건의 프로젝트를 따른다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatBotService {
    private static final int SEARCH_LIMIT = 10;
    private static final int SUGGEST_LIMIT = 8;
    private static final Pattern COLUMN_NAME = Pattern.compile("\\b[A-Za-z][A-Za-z0-9]*(?:_[A-Za-z0-9]+)+\\b");
    private static final Pattern CHECK_INTENT = Pattern.compile("확인|여부|체크|맞나|맞는지|검토|표준인지");
    private static final Set<String> NO_PROJECT_COMMANDS = Set.of("/승인", "/반려", "/도움말", "/help");
    private static final Pattern REQUEST_INTENT = Pattern.compile("신청|필요해|필요합|필요한데|추가해|추가하고|추가 요청|만들어|등록해|등록하고|등록 요청|등록요청");

    private final ChatService chatService;
    private final StdDao stdDao;
    private final StdRequestService stdRequestService;
    private final StdVerifyService stdVerifyService;

    @Async("chatBotExecutor")
    public void handle(BaseMap channel, String userId, Integer projectId, String content, String fileNm, String fileContent) {
        String channelId = (String) channel.get("channelId");
        String text = content == null ? "" : content.trim();
        boolean hasFile = fileContent != null && !fileContent.isBlank();

        String command = text.startsWith("/") ? text.split("\\s+", 2)[0] : null;
        String arg = command != null && text.length() > command.length() ? text.substring(command.length()).trim() : "";
        String channelSe = str(channel.get("channelSe"));

        if (command == null && !hasFile && !needsReply(channelSe, text)) {
            return;
        }

        if (projectId == null && (command == null || !NO_PROJECT_COMMANDS.contains(command))) {
            chatService.postBot(channelId, "표준사전은 프로젝트마다 다릅니다. 상단에서 프로젝트를 선택한 뒤 다시 입력해 주세요.");
            return;
        }

        chatService.typing(channelId, true);
        try {
            if (hasFile) {
                stdVerifyService.verify(channelId, projectId, fileContent, fileNm, userId);
            } else if (command != null) {
                switch (command) {
                    case "/조회" -> search(channelId, projectId, arg);
                    case "/신청" -> stdRequestService.createDraft(channel, userId, projectId, text);
                    case "/검증" -> stdVerifyService.verify(channelId, projectId, arg, null, userId);
                    case "/승인" -> approveByCommand(channelId, userId, arg);
                    case "/반려" -> rejectByCommand(channelId, userId, arg);
                    case "/도움말", "/help" -> postHelp(channelId, null);
                    default -> postHelp(channelId, "알 수 없는 명령입니다: " + command);
                }
            } else {
                if ("DM".equals(channelSe)) {
                    replyInDm(channel, userId, projectId, text);
                } else {
                    checkStandard(channelId, projectId, text);
                }
            }
        } catch (IllegalStateException | IllegalArgumentException e) {
            chatService.postBot(channelId, e.getMessage());
        } catch (Exception e) {
            log.error("[chat-bot] {} : {}", channelId, text, e);
            chatService.postBot(channelId, "요청을 처리하는 중 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
        } finally {
            chatService.typing(channelId, false);
        }
    }

    /** 명령이 아닌 일반 메시지에 봇이 응답할지 */
    private boolean needsReply(String channelSe, String text) {
        return switch (channelSe) {
            case "DM" -> !text.isEmpty();
            case "APPROVAL" -> false;
            default -> !columnNames(text).isEmpty() && CHECK_INTENT.matcher(text).find();
        };
    }

    /** 표준봇 DM 자연어 : 검증 → 신청 → 조회 순으로 의도를 고른다. */
    private void replyInDm(BaseMap channel, String userId, Integer projectId, String text) {
        String channelId = (String) channel.get("channelId");
        List<String> names = columnNames(text);
        if (!names.isEmpty()) {
            stdVerifyService.verify(channelId, projectId, String.join(" ", names), null, userId);
        } else if (REQUEST_INTENT.matcher(text).find()) {
            stdRequestService.createDraft(channel, userId, projectId, text);
        } else {
            search(channelId, projectId, text);
        }
    }

    /* ═══════════════ /조회 (UID_DST_CHT_002) ═══════════════ */

    private void search(String channelId, Integer projectId, String keyword) {
        if (keyword.isEmpty()) {
            postHelp(channelId, "조회할 단어 또는 영문약어를 입력해 주세요. 예) /조회 고객");
            return;
        }

        List<BaseMap> list = stdDao.searchStdList(new BaseMap()
                .set("keyword", ChatService.escapeLike(keyword))
                .set("limit", SEARCH_LIMIT + 1)
                .set("projectId", projectId));
        boolean more = list.size() > SEARCH_LIMIT;
        if (more) {
            list = list.subList(0, SEARCH_LIMIT);
        }

        if (list.isEmpty()) {
            List<BaseMap> similar = getSimilarList(keyword, projectId);
            CardBuilder card = new CardBuilder(similar.isEmpty() ? "조회 결과 없음" : "유사 항목 (" + similar.size() + "건)");
            for (BaseMap row : similar) {
                card.row(str(row.get("stdNm")), str(row.get("engAbbrNm")) + " · 유사도 " + percent(row.get("score")));
            }
            card.button("표준단어 신청", "MOVE_CHANNEL", "channelSe", "DM", "prefill", "/신청 " + keyword);
            chatService.postBotCard(channelId,
                    String.format("\"%s\" 으로 시작하는 표준단어 · 표준용어가 없습니다.%s", keyword,
                            similar.isEmpty() ? " 신규 신청이 필요합니다." : " 비슷한 항목을 확인하세요."),
                    "SEARCH", card.build());
            return;
        }

        long wordCnt = list.stream().filter(r -> "WORD".equals(r.get("stdSe"))).count();
        long termCnt = list.stream().filter(r -> "TERM".equals(r.get("stdSe"))).count();
        long synCnt = list.size() - wordCnt - termCnt;
        List<String> counts = new ArrayList<>();
        if (wordCnt > 0) {
            counts.add("표준단어 " + wordCnt + "건");
        }
        if (termCnt > 0) {
            counts.add("표준용어 " + termCnt + "건");
        }
        if (synCnt > 0) {
            counts.add("동의어 " + synCnt + "건");
        }

        CardBuilder card = new CardBuilder(String.format("%s 조회 결과 (%d건%s)",
                termCnt == 0 && synCnt == 0 ? "표준단어" : "표준사전", list.size(), more ? "+" : ""));
        for (BaseMap row : list) {
            String sttsCd = str(row.get("sttsCd"));
            String value = str(row.get("engAbbrNm")) + " · " + str(row.get("formNm")) + " · " + sttsNm(sttsCd);
            if ("SYN".equals(row.get("stdSe")) && row.get("refNm") != null) {
                value = str(row.get("engAbbrNm")) + " · 동의어 → " + row.get("refNm") + "(" + row.get("refAbbr") + ")";
            }
            card.row(str(row.get("stdNm")), value, "DEPRECATED".equals(sttsCd) ? "danger" : "WAIT".equals(sttsCd) ? "warn" : null);
        }
        if (more) {
            card.status("결과가 " + SEARCH_LIMIT + "건을 넘습니다. 전체 목록은 표준단어 관리 화면에서 확인하세요.", "muted");
        }
        card.button("표준사전에서 보기", "MOVE_MENU", "menuNm", "표준단어 관리")
                .button("유사어 보기", "SIMILAR", "keyword", keyword);

        chatService.postBotCard(channelId,
                String.format("\"%s\" 으로 시작하는 %s을 찾았습니다.", keyword, String.join(" · ", counts)),
                "SEARCH", card.build());

        // 폐기예정 단어는 대체 단어를 함께 안내
        list.stream()
                .filter(r -> "DEPRECATED".equals(r.get("sttsCd")) && r.get("refNm") != null)
                .findFirst()
                .ifPresent(r -> chatService.postBotCard(channelId,
                        String.format("%s %s 변경으로 %s(%s)에 통합되었습니다.",
                                ChatService.topic(str(r.get("stdNm"))), r.get("rplcDt") != null ? r.get("rplcDt") : "", r.get("refNm"), r.get("refAbbr")),
                        "REPLACE",
                        new CardBuilder("대체 표준단어")
                                .row(str(r.get("refNm")), str(r.get("refAbbr")) + " · 사용", "ok")
                                .row("변경일", str(r.get("rplcDt")))
                                .button("변경 상세 보기", "MOVE_MENU", "menuNm", "변경 상세")
                                .build()));
    }

    /** 유사어 보기 (pg_trgm 상위 5건) */
    public List<BaseMap> getSimilarList(String keyword, Integer projectId) {
        if (keyword == null || keyword.isBlank() || projectId == null) {
            return List.of();
        }
        return stdDao.getSimilarStdList(new BaseMap().set("keyword", keyword.trim()).set("projectId", projectId));
    }

    /**
     * /조회 입력 중 미리보기 : /조회 와 같은 앞글자 검색이라, 여기 나온 항목은 실행해도 그대로 걸린다.
     * 앞글자로 걸리는 항목이 없으면 유사 항목을 matchSe = SIMILAR 로 돌려준다. (실행하면 '조회 결과 없음' 카드)
     */
    public BaseMap getSuggestList(String keyword, Integer projectId) {
        if (keyword == null || keyword.isBlank() || projectId == null) {
            return new BaseMap().set("matchSe", "NONE").set("list", List.of());
        }
        List<BaseMap> list = stdDao.searchStdList(new BaseMap()
                .set("keyword", ChatService.escapeLike(keyword.trim()))
                .set("limit", SUGGEST_LIMIT)
                .set("projectId", projectId));
        if (!list.isEmpty()) {
            return new BaseMap().set("matchSe", "PREFIX").set("list", list);
        }
        return new BaseMap().set("matchSe", "SIMILAR").set("list", getSimilarList(keyword, projectId));
    }

    /* ═══════════════ 표준 여부 확인 (UID_DST_CHT_001) ═══════════════ */

    private void checkStandard(String channelId, Integer projectId, String text) {
        List<String> names = columnNames(text);
        if (names.isEmpty()) {
            return;
        }

        List<BaseMap> results = new ArrayList<>();
        CardBuilder card = new CardBuilder("표준 여부 확인 결과");
        String firstUnregistered = null;
        int registeredCnt = 0;

        for (String name : names) {
            BaseMap param = new BaseMap().set("abbr", name).set("projectId", projectId);
            BaseMap term = stdDao.getTermByAbbr(param);
            BaseMap word = term == null ? stdDao.getWordByAbbr(param) : null;

            String value;
            String tone;
            if (term != null) {
                value = "등록 · " + term.get("termNm") + " (표준)";
                tone = null;
                registeredCnt++;
            } else if (word != null && !"DEPRECATED".equals(word.get("sttsCd"))) {
                value = "등록 · " + word.get("wordNm") + " (표준단어)";
                tone = null;
                registeredCnt++;
            } else if (word != null) {
                value = "폐기예정 · " + word.get("wordNm") + " (대체 단어 확인)";
                tone = "warn";
            } else {
                value = "미등록 · 신청 필요";
                tone = "danger";
                if (firstUnregistered == null) {
                    firstUnregistered = name;
                }
            }
            card.row(name, value, tone);
            results.add(new BaseMap().set("colNm", name).set("result", value));
        }

        if (firstUnregistered != null) {
            card.button("표준단어 신청", "MOVE_CHANNEL", "channelSe", "DM", "prefill", "/신청 " + firstUnregistered + " ");
        }
        card.button("전체 결과 보기", "SHOW_LIST", "key", "results")
                .data("results", CardBuilder.table("표준 여부 확인 결과",
                        List.of(new String[]{"colNm", "입력값"}, new String[]{"result", "결과"}), results));

        chatService.postBotCard(channelId,
                String.format("%d건 중 %d건이 표준 등록 상태입니다. 상세는 아래 카드를 확인하세요.", names.size(), registeredCnt),
                "STD_CHECK", card.build());
    }

    /* ═══════════════ /승인 · /반려 (UID_DST_CHT_005) ═══════════════ */

    private void approveByCommand(String channelId, String userId, String arg) {
        BaseMap req = findReq(channelId, arg, "/승인 [신청번호]  예) /승인 REQ-2026-0912");
        if (req != null) {
            stdRequestService.approve(req.get("reqSn"), null, userId);
        }
    }

    private void rejectByCommand(String channelId, String userId, String arg) {
        BaseMap req = findReq(channelId, arg, "/반려 [신청번호] [사유]  예) /반려 REQ-2026-0912 약어 중복");
        if (req == null) {
            return;
        }
        String[] tokens = arg.split("\\s+", 2);
        String reason = tokens.length > 1 ? tokens[1].trim() : "";
        if (reason.isEmpty()) {
            chatService.postBot(channelId, "반려 사유를 입력해 주세요. 예) /반려 " + req.get("reqNo") + " 약어 중복");
            return;
        }
        stdRequestService.reject(req.get("reqSn"), reason, userId);
    }

    private BaseMap findReq(String channelId, String arg, String usage) {
        String reqNo = arg.isEmpty() ? "" : arg.split("\\s+")[0];
        if (reqNo.isEmpty()) {
            chatService.postBot(channelId, "신청번호를 입력해 주세요. " + usage);
            return null;
        }
        BaseMap req = stdRequestService.getReqByNo(reqNo);
        if (req == null) {
            chatService.postBot(channelId, "신청번호 " + reqNo + " 를 찾을 수 없습니다.");
        }
        return req;
    }

    /* ═══════════════ 도움말 ═══════════════ */

    private void postHelp(String channelId, String message) {
        BaseMap card = new CardBuilder("명령어 도움말")
                .row("/조회 [단어 또는 영문약어]", "표준단어 · 표준용어 · 동의어 조회")
                .row("/신청 [한글명] [영문약어]", "단어 · 용어 · 도메인 신청 (자연어 가능)")
                .row("/신청 도메인 [한글명] [약어] [타입]", "도메인만 신청  예) /신청 도메인 날짜 DATE VARCHAR(8)")
                .row("/신청 코드 [용어명] [코드:코드명, ...]", "코드성 용어 · 코드값 신청  예) /신청 코드 성별코드 M:남자, F:여자")
                .row("/검증 [용어 목록]", "용어 조합 · 도메인 적합성 검증 (SQL 첨부 가능)")
                .row("/승인 [신청번호]", "신청 건 승인 (표준관리자)")
                .row("/반려 [신청번호] [사유]", "신청 건 반려 (표준관리자)")
                .build();
        chatService.postBotCard(channelId, message != null ? message : "사용할 수 있는 명령어입니다.", "HELP", card);
    }

    /* ═══════════════ 공통 ═══════════════ */

    /** 메시지 안의 컬럼명 (CUST_NM 처럼 _ 로 이어진 영문) */
    private static List<String> columnNames(String text) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = COLUMN_NAME.matcher(text);
        while (matcher.find() && names.size() < 20) {
            names.add(matcher.group().toUpperCase());
        }
        return new ArrayList<>(names);
    }

    private static String sttsNm(String sttsCd) {
        return switch (sttsCd) {
            case "USE" -> "사용";
            case "WAIT" -> "승인대기";
            case "DEPRECATED" -> "폐기예정";
            default -> sttsCd;
        };
    }

    private static String percent(Object score) {
        if (score == null) {
            return "";
        }
        return Math.round(Double.parseDouble(score.toString()) * 100) + "%";
    }
}
