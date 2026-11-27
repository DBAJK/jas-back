package jas.jasback.domain.chat.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.dao.ChatDao;
import jas.jasback.domain.project.dao.ProjectDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 채널 접근 권한 : REST(ChatService)와 STOMP 구독(StompAuthInterceptor)이 같이 쓴다.
 * (ChatService 는 SimpMessagingTemplate 을 써서 STOMP 설정에서 바로 주입하면 순환 참조가 생긴다)
 *  - 프로젝트 채널 : 그 프로젝트에 속한 사용자만
 *  - 표준봇 DM     : 소유자만
 *  - 승인 채널     : 그 프로젝트의 표준관리자만 (프로젝트 권한 MNGR, ChatDao.stdMngr)
 */
@Component
@RequiredArgsConstructor
public class ChatAccessChecker {
    private final ChatDao chatDao;
    private final ProjectDao projectDao;

    /** 접근할 수 있으면 채널을, 없으면 예외 */
    public BaseMap check(String channelId, String userId) {
        BaseMap channel = chatDao.getChannel(new BaseMap().set("channelId", channelId));
        if (channel == null) {
            throw new IllegalArgumentException("존재하지 않는 채널입니다.");
        }
        Object projectId = channel.get("projectId");
        if (projectId != null
                && projectDao.countProjectUser(new BaseMap().set("userId", userId).set("projectId", projectId)) == 0) {
            throw new IllegalStateException("이 프로젝트의 채널에 접근할 수 없습니다.");
        }
        if ("DM".equals(channel.get("channelSe")) && !userId.equals(channel.get("ownerId"))) {
            throw new IllegalStateException("접근할 수 없는 채널입니다.");
        }
        if ("APPROVAL".equals(channel.get("channelSe")) && !isManager(userId, projectId)) {
            throw new IllegalStateException("승인 채널은 표준관리자만 볼 수 있습니다.");
        }
        return channel;
    }

    public boolean canAccess(String channelId, String userId) {
        try {
            check(channelId, userId);
            return true;
        } catch (IllegalArgumentException | IllegalStateException e) {
            return false;
        }
    }

    /** 표준관리자인지 (승인 · 반려는 이것만). projectId 가 null 이면 어느 프로젝트든 */
    public boolean isManager(String userId, Object projectId) {
        return chatDao.getManagerCount(new BaseMap().set("userId", userId).set("projectId", projectId)) > 0;
    }

    /** 시스템 관리자인지 (시스템 권한 admin) : 채팅 메시지를 지울 수 있다 */
    public boolean isSysAdmin(String userId) {
        return chatDao.countSysAdmin(new BaseMap().set("userId", userId)) > 0;
    }

    /** 그 프로젝트의 표준관리자 ID (알림 받는 사람) */
    public java.util.List<String> managerIds(Object projectId) {
        return chatDao.getManagerList(new BaseMap().set("projectId", projectId)).stream()
                .map((m) -> String.valueOf(m.get("userId"))).toList();
    }

    /** 표준사전을 바로 고칠 수 있는지 : 그 프로젝트의 표준관리자 또는 DB관리자(시스템 권한 dbadmin, 모든 프로젝트) */
    public boolean canEditStd(String userId, Object projectId) {
        return isManager(userId, projectId) || projectDao.countDbAdmin(new BaseMap().set("userId", userId)) > 0;
    }
}
