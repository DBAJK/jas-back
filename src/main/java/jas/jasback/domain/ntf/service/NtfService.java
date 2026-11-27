package jas.jasback.domain.ntf.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jas.jasback.com.BaseMap;
import jas.jasback.domain.ntf.dao.NtfDao;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.regex.Pattern;

/**
 * 알림 (UID_DST_NTF_001)
 *   - 만들기 : 신청 · 승인 · 반려 · 표준 반영 · 검증이 끝날 때 notify(...) 를 부른다
 *     부른 쪽 트랜잭션이 커밋된 뒤 별도 트랜잭션으로 저장하고, 실패해도 부른 쪽 처리에는 영향을 주지 않는다
 *     (sql/06_ntf.sql 을 적용하기 전에도 신청 · 승인은 그대로 동작한다)
 *   - 실시간 : 받는 사람마다 STOMP /topic/ntf/{userId} 로 {eventType: NTF, ntf, unreadCnt} 를 보낸다 (본인만 구독, StompAuthInterceptor)
 *   - 알림 설정에서 끈 유형은 만들지 않는다
 */
@Slf4j
@Service
public class NtfService {
    public static final String TOPIC = "/topic/ntf/";
    public static final List<String> NTF_TY = List.of("APRV_REQ", "APPROVED", "REJECTED", "STD_CHG", "VERIFY", "MENTION");
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private final NtfDao ntfDao;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate newTx;

    public NtfService(NtfDao ntfDao, SimpMessagingTemplate messagingTemplate, ObjectMapper objectMapper,
                      PlatformTransactionManager transactionManager) {
        this.ntfDao = ntfDao;
        this.messagingTemplate = messagingTemplate;
        this.objectMapper = objectMapper;
        this.newTx = new TransactionTemplate(transactionManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /* ═══════════════ 만들기 ═══════════════ */

    /**
     * 알림을 만든다. 받는 사람 중 exceptIds 는 뺀다
     * @param linkUrl   [이동] 화면 메뉴 URL (예: /chat/ChatRoom)
     * @param linkState [이동] 화면에 넘길 값 (예: {channelId})
     */
    public void notify(Collection<String> rcvrIds, Collection<String> exceptIds, Object projectId, String ntfTy,
                       String ntfTtl, String ntfCn, String linkUrl, Map<String, ?> linkState) {
        Set<String> targets = new LinkedHashSet<>();
        if (rcvrIds != null) {
            rcvrIds.stream().filter(id -> id != null && !id.isBlank()).forEach(targets::add);
        }
        if (exceptIds != null) {
            targets.removeAll(exceptIds);
        }
        if (targets.isEmpty()) {
            return;
        }
        BaseMap param = new BaseMap()
                .set("rcvrIds", new ArrayList<>(targets))
                .set("projectId", projectId == null ? null : String.valueOf(projectId))
                .set("ntfTy", ntfTy)
                .set("ntfTtl", cut(ntfTtl, 200))
                .set("ntfCn", cut(ntfCn, 1000))
                .set("linkUrl", linkUrl)
                .set("linkState", linkState == null ? null : toJson(linkState));

        Runnable task = () -> save(param);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** 프로젝트 사용자 (표준 변경 알림 대상). 조회에 실패하면 빈 목록 */
    public List<String> getProjectUserIds(Object projectId) {
        try {
            return ntfDao.getProjectUserIds(new BaseMap().set("projectId", String.valueOf(projectId)));
        } catch (Exception e) {
            log.warn("[ntf] 프로젝트 사용자 조회 실패 : {}", e.getMessage());
            return List.of();
        }
    }

    private void save(BaseMap param) {
        try {
            List<BaseMap> created = newTx.execute(status -> ntfDao.insertNtf(param));
            if (created == null) {
                return;
            }
            for (BaseMap ntf : created) {
                String userId = String.valueOf(ntf.get("rcvrId"));
                messagingTemplate.convertAndSend(TOPIC + userId, new BaseMap()
                        .set("eventType", "NTF")
                        .set("ntf", ntf)
                        .set("unreadCnt", ntfDao.getUnreadCnt(new BaseMap().set("userId", userId))));
            }
        } catch (Exception e) {
            // 알림 실패가 신청 · 승인 흐름을 막지 않는다 (06_ntf.sql 미적용 등)
            log.warn("[ntf] 알림 저장 실패 ({} {}) : {}", param.get("ntfTy"), param.get("ntfTtl"), e.getMessage());
        }
    }

    /* ═══════════════ 알림 목록 화면 ═══════════════ */

    public List<BaseMap> getNtfList(Map<String, ?> body, String userId) {
        String ntfTy = str(body.get("ntfTy"));
        String readYn = str(body.get("readYn"));
        if (!ntfTy.isEmpty() && !NTF_TY.contains(ntfTy)) throw new IllegalArgumentException("알림 유형이 올바르지 않습니다.");
        if (!readYn.isEmpty() && !List.of("Y", "N").contains(readYn)) throw new IllegalArgumentException("읽음 상태가 올바르지 않습니다.");
        return ntfDao.getNtfList(new BaseMap()
                .set("userId", userId)
                .set("ntfTy", ntfTy)
                .set("readYn", readYn)
                .set("fromDt", date(body.get("fromDt")))
                .set("toDt", date(body.get("toDt"))));
    }

    public BaseMap getUnreadCnt(String userId) {
        return new BaseMap().set("unreadCnt", ntfDao.getUnreadCnt(new BaseMap().set("userId", userId)));
    }

    public BaseMap read(Object ntfSn, String userId) {
        if (str(ntfSn).isEmpty()) throw new IllegalArgumentException("알림을 골라 주세요.");
        ntfDao.updateRead(new BaseMap().set("ntfSn", str(ntfSn)).set("userId", userId));
        return getUnreadCnt(userId);
    }

    public BaseMap readAll(Map<String, ?> body, String userId) {
        String ntfTy = str(body.get("ntfTy"));
        if (!ntfTy.isEmpty() && !NTF_TY.contains(ntfTy)) throw new IllegalArgumentException("알림 유형이 올바르지 않습니다.");
        int res = ntfDao.updateReadAll(new BaseMap().set("userId", userId).set("ntfTy", ntfTy));
        return getUnreadCnt(userId).set("res", res);
    }

    /* ═══════════════ 알림 설정 ═══════════════ */

    /** 유형별 수신 여부 (설정하지 않은 유형은 Y) */
    public List<BaseMap> getSetList(String userId) {
        Map<String, String> saved = new HashMap<>();
        for (BaseMap row : ntfDao.getSetList(new BaseMap().set("userId", userId))) {
            saved.put(str(row.get("ntfTy")), str(row.get("rcvYn")));
        }
        List<BaseMap> list = new ArrayList<>();
        for (String ty : NTF_TY) {
            list.add(new BaseMap().set("ntfTy", ty).set("rcvYn", saved.getOrDefault(ty, "Y")));
        }
        return list;
    }

    public List<BaseMap> saveSetList(Map<String, ?> body, String userId) {
        List<?> items = body.get("items") instanceof List<?> l ? l : List.of();
        newTx.executeWithoutResult(status -> {
            for (Object item : items) {
                Map<?, ?> row = item instanceof Map<?, ?> m ? m : Map.of();
                String ty = str(row.get("ntfTy"));
                if (!NTF_TY.contains(ty)) throw new IllegalArgumentException("알림 유형이 올바르지 않습니다.");
                ntfDao.mergeSet(new BaseMap().set("userId", userId).set("ntfTy", ty)
                        .set("rcvYn", "N".equalsIgnoreCase(str(row.get("rcvYn"))) ? "N" : "Y"));
            }
        });
        return getSetList(userId);
    }

    /* ═══════════════ 공통 ═══════════════ */

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    private static String cut(String value, int max) {
        if (value == null) return null;
        return value.length() > max ? value.substring(0, max - 1) + "…" : value;
    }

    private static String date(Object value) {
        String v = str(value);
        if (v.isEmpty()) return "";
        if (!DATE.matcher(v).matches()) throw new IllegalArgumentException("기간은 YYYY-MM-DD 형식으로 입력해 주세요.");
        return v;
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString().trim();
    }
}
