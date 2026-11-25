package jas.jasback.domain.chat.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.dao.ChatDao;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 채널 · 메시지 저장과 STOMP 브로드캐스트
 * 구독 경로 /topic/chat/{channelId} 로 {eventType: MESSAGE | UPDATE | TYPING, message, ...} 를 보낸다.
 */
@Service
@RequiredArgsConstructor
public class ChatService {
    public static final String BOT_ID = "BOT";
    private static final String TOPIC = "/topic/chat/";
    private static final String DM_PREFIX = "DM_";
    private static final int PAGE_SIZE = 50;

    private final ChatDao chatDao;
    private final ChatAccessChecker accessChecker;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;

    /* ═══════════════ 채널 ═══════════════ */

    /**
     * 채널 목록 : 선택한 프로젝트의 채널 + 공용 채널. 승인 채널은 그 프로젝트의 표준관리자만 본다.
     * 처음 접속하면 이 프로젝트의 표준봇 DM 채널을 만들고 채널에 자동 참여한다.
     * (협의 · 승인 채널은 프로젝트를 만들 때 함께 만든다 : createProjectChannels)
     */
    public BaseMap getChannelList(String userId, Integer projectId) {
        boolean manager = accessChecker.isManager(userId, projectId);
        BaseMap param = new BaseMap()
                .set("userId", userId)
                .set("projectId", projectId)
                .set("channelId", DM_PREFIX + userId + "_" + projectId)
                .set("mngrYn", manager ? "Y" : "N");
        chatDao.insertDmChannel(param);
        chatDao.joinPublicChannels(param);

        return new BaseMap()
                .set("channels", chatDao.getChannelList(param))
                .set("isManager", manager)
                .set("userId", userId);
    }

    /** 우측 정보 패널 (승인자는 선택한 프로젝트의 표준관리자, 프로젝트가 없으면 전체) */
    public BaseMap getChannelInfo(String channelId, String userId, Integer projectId) {
        BaseMap channel = getAccessibleChannel(channelId, userId);
        BaseMap param = new BaseMap().set("channelId", channelId);
        BaseMap count = chatDao.getChannelMemberCount(param);

        return channel
                .set("mngrCnt", count.get("mngrCnt"))
                .set("rqstrCnt", count.get("rqstrCnt"))
                .set("pinList", chatDao.getPinMessageList(param))
                .set("managers", getManagerList(projectId));
    }

    public BaseMap getAccessibleChannel(String channelId, String userId) {
        return accessChecker.check(channelId, userId);
    }

    /** 프로젝트의 채널 (예: 신청 건 프로젝트의 승인 채널) */
    public BaseMap getChannelBySe(String channelSe, Object projectId) {
        if (projectId == null) {
            return null;
        }
        return chatDao.getChannelBySe(new BaseMap().set("channelSe", channelSe).set("projectId", projectId));
    }

    /** 프로젝트를 만들 때 : 협의 · 승인 채널 */
    public void createProjectChannels(Object projectId, String userId) {
        chatDao.insertProjectChannels(new BaseMap().set("projectId", projectId).set("loginUserId", userId));
    }

    /** 프로젝트를 삭제할 때 : 그 프로젝트 채널을 닫는다 (메시지는 남긴다) */
    public void closeProjectChannels(Object projectId) {
        chatDao.closeProjectChannels(new BaseMap().set("projectId", projectId));
    }

    /* ═══════════════ 메시지 ═══════════════ */

    /** 메시지 목록 (오래된 순). beforeMsgId 가 있으면 그 이전 메시지를 가져온다. */
    public List<BaseMap> getMessageList(String channelId, Object beforeMsgId, String userId) {
        getAccessibleChannel(channelId, userId);

        BaseMap param = new BaseMap()
                .set("channelId", channelId)
                .set("beforeMsgId", beforeMsgId)
                .set("size", PAGE_SIZE);
        List<BaseMap> list = new ArrayList<>(chatDao.getMessageList(param));
        Collections.reverse(list);
        return list;
    }

    public BaseMap sendUserMessage(String userId, BaseMap channel, String content, String fileNm) {
        String channelId = (String) channel.get("channelId");
        chatDao.joinChannel(new BaseMap().set("channelId", channelId).set("userId", userId));

        BaseMap message = new BaseMap()
                .set("channelId", channelId)
                .set("sndrId", userId)
                .set("msgSe", "USER")
                .set("msgCn", content)
                .set("cardSe", null)
                .set("cardData", null)
                .set("fileNm", fileNm);
        return insertAndBroadcast(message);
    }

    public List<BaseMap> searchMessageList(String channelId, String keyword, String userId) {
        getAccessibleChannel(channelId, userId);
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        return chatDao.searchMessageList(new BaseMap()
                .set("channelId", channelId)
                .set("keyword", escapeLike(keyword.trim())));
    }

    public BaseMap updatePin(Object msgId, String pinYn, String userId) {
        BaseMap message = getMessage(msgId);
        if (message == null) {
            throw new IllegalArgumentException("존재하지 않는 메시지입니다.");
        }
        getAccessibleChannel((String) message.get("channelId"), userId);

        chatDao.updatePin(new BaseMap().set("msgId", msgId).set("pinYn", "Y".equals(pinYn) ? "Y" : "N"));
        BaseMap saved = getMessage(msgId);
        send((String) saved.get("channelId"), event("UPDATE", saved));
        return saved;
    }

    public void markRead(String channelId, Object msgId, String userId) {
        if (channelId == null || msgId == null) {
            return;
        }
        chatDao.updateLastRead(new BaseMap()
                .set("channelId", channelId)
                .set("msgId", msgId)
                .set("userId", userId));
    }

    public BaseMap getMessage(Object msgId) {
        return chatDao.getMessage(new BaseMap().set("msgId", msgId));
    }

    /* ═══════════════ 표준봇 ═══════════════ */

    public BaseMap postBot(String channelId, String text) {
        return postBotCard(channelId, text, null, null);
    }

    public BaseMap postBotCard(String channelId, String text, String cardSe, BaseMap card) {
        BaseMap message = new BaseMap()
                .set("channelId", channelId)
                .set("sndrId", BOT_ID)
                .set("msgSe", "BOT")
                .set("msgCn", text)
                .set("cardSe", cardSe)
                .set("cardData", card == null ? null : toJson(card))
                .set("fileNm", null);
        return insertAndBroadcast(message);
    }

    /** 이미 보낸 카드 내용 변경 (버튼 처리 후 상태 표시 등) */
    public void updateCard(Object msgId, BaseMap card) {
        if (msgId == null) {
            return;
        }
        chatDao.updateCardData(new BaseMap().set("msgId", msgId).set("cardData", toJson(card)));
        BaseMap saved = getMessage(msgId);
        if (saved != null) {
            send((String) saved.get("channelId"), event("UPDATE", saved));
        }
    }

    /** 표준봇 응답 준비 중 표시 */
    public void typing(String channelId, boolean typing) {
        messagingTemplate.convertAndSend(TOPIC + channelId, new BaseMap()
                .set("eventType", "TYPING")
                .set("channelId", channelId)
                .set("typing", typing));
    }

    /* ═══════════════ 사용자 · 권한 ═══════════════ */

    /** 그 프로젝트의 표준관리자인지 */
    public boolean isManager(String userId, Object projectId) {
        return accessChecker.isManager(userId, projectId);
    }

    /** 신청 건의 프로젝트 표준관리자인지 (승인 · 반려) */
    public void checkManager(String userId, Object projectId) {
        if (!accessChecker.isManager(userId, projectId)) {
            throw new IllegalStateException("승인 권한이 없습니다. (이 프로젝트의 표준관리자 · 위임자만 처리할 수 있습니다)");
        }
    }

    /** 표준관리자 목록. projectId 가 null 이면 전체 프로젝트 */
    public List<BaseMap> getManagerList(Object projectId) {
        return chatDao.getManagerList(new BaseMap().set("projectId", projectId));
    }

    public String getUserNm(String userId) {
        String userNm = chatDao.getUserNm(new BaseMap().set("userId", userId));
        return userNm != null ? userNm : userId;
    }

    /* ═══════════════ 공통 ═══════════════ */

    public String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON 변환 중 오류가 발생했습니다.", e);
        }
    }

    /** 받침에 맞는 조사 : topic("고객등급") → "고객등급은", topic("회원") → "회원은" / 한글이 아니면 "은(는)" */
    public static String topic(String word) {
        if (word == null || word.isEmpty()) {
            return "";
        }
        char last = word.charAt(word.length() - 1);
        if (last < 0xAC00 || last > 0xD7A3) {
            return word + "은(는)";
        }
        return word + ((last - 0xAC00) % 28 != 0 ? "은" : "는");
    }

    public static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private BaseMap insertAndBroadcast(BaseMap message) {
        chatDao.insertMessage(message);
        BaseMap saved = getMessage(message.get("msgId"));
        send((String) saved.get("channelId"), event("MESSAGE", saved));
        return saved;
    }

    private BaseMap event(String eventType, BaseMap message) {
        return new BaseMap()
                .set("eventType", eventType)
                .set("channelId", message.get("channelId"))
                .set("message", message);
    }

    /** 트랜잭션 안에서 호출되면 커밋 이후에 보낸다. (롤백된 메시지가 화면에 보이지 않도록) */
    private void send(String channelId, BaseMap payload) {
        String destination = TOPIC + channelId;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    messagingTemplate.convertAndSend(destination, payload);
                }
            });
        } else {
            messagingTemplate.convertAndSend(destination, payload);
        }
    }
}
