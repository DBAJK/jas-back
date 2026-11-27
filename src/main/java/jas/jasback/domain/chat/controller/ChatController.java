package jas.jasback.domain.chat.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.utilProject;
import jas.jasback.domain.chat.service.ChatBotService;
import jas.jasback.domain.chat.service.ChatService;
import jas.jasback.domain.chat.service.StdRequestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 채팅 (UID_DST_CHT_001 ~ 005)
 * 실시간 수신은 STOMP /topic/chat/{channelId}, 전송 · 버튼 처리는 이 REST API 로 한다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/chat")
public class ChatController {
    private static final int MAX_CONTENT_LENGTH = 4000;
    private static final int MAX_FILE_LENGTH = 1_000_000;

    private final ChatService chatService;
    private final ChatBotService chatBotService;
    private final StdRequestService stdRequestService;

    /* ───── 채널 ───── */

    @GetMapping("/channel")
    public BaseMap getChannelList(@RequestAttribute("loginUserId") String loginUserId,
                                  @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return chatService.getChannelList(loginUserId, utilProject.require(projectId));
    }

    @GetMapping("/channel/info")
    public BaseMap getChannelInfo(@RequestParam String channelId,
                                  @RequestAttribute("loginUserId") String loginUserId,
                                  @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return chatService.getChannelInfo(channelId, loginUserId, projectId);
    }

    /* ───── 메시지 ───── */

    @GetMapping("/message")
    public List<BaseMap> getMessageList(@RequestParam String channelId,
                                        @RequestParam(required = false) Long beforeMsgId,
                                        @RequestAttribute("loginUserId") String loginUserId) {
        return chatService.getMessageList(channelId, beforeMsgId, loginUserId);
    }

    @PostMapping("/message")
    public BaseMap sendMessage(@RequestBody Map<String, Object> body,
                               @RequestAttribute("loginUserId") String loginUserId,
                               @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        String channelId = text(body.get("channelId"));
        String content = text(body.get("content"));
        String fileNm = body.get("fileNm") != null ? text(body.get("fileNm")) : null;
        String fileContent = body.get("fileContent") != null ? body.get("fileContent").toString() : null;

        if (content.isEmpty() && (fileContent == null || fileContent.isBlank())) {
            throw new IllegalArgumentException("메시지를 입력해 주세요.");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + MAX_CONTENT_LENGTH + "자까지 보낼 수 있습니다.");
        }
        if (fileContent != null && fileContent.length() > MAX_FILE_LENGTH) {
            throw new IllegalArgumentException("첨부 파일은 1MB 이하만 보낼 수 있습니다.");
        }

        BaseMap channel = chatService.getAccessibleChannel(channelId, loginUserId);
        String messageText = content.isEmpty() ? (fileNm != null ? fileNm : "첨부 파일") + " 검증 요청" : content;
        BaseMap message = chatService.sendUserMessage(loginUserId, channel, messageText, fileNm);
        chatService.markRead(channelId, message.get("msgId"), loginUserId);

        // 표준봇 응답은 비동기 (AI 추천 최대 10초). 조회 · 신청 · 검증은 채널의 프로젝트 표준사전 기준
        // (보안 점검 L1 : 헤더 프로젝트를 쓰면 A 프로젝트 채널에서 B 프로젝트 신청서를 만들 수 있다. 공용 채널만 헤더 값을 쓴다)
        Object channelProject = channel.get("projectId");
        Integer botProjectId = channelProject == null ? projectId : Integer.valueOf(channelProject.toString());
        chatBotService.handle(channel, loginUserId, botProjectId, content, fileNm, fileContent);
        return message;
    }

    @PutMapping("/read")
    public BaseMap markRead(@RequestBody Map<String, Object> body,
                            @RequestAttribute("loginUserId") String loginUserId) {
        chatService.markRead(text(body.get("channelId")), body.get("msgId"), loginUserId);
        return new BaseMap().set("res", 1);
    }

    @GetMapping("/message/search")
    public List<BaseMap> searchMessageList(@RequestParam String channelId,
                                           @RequestParam String keyword,
                                           @RequestAttribute("loginUserId") String loginUserId) {
        return chatService.searchMessageList(channelId, keyword, loginUserId);
    }

    @PutMapping("/message/pin")
    public BaseMap updatePin(@RequestBody Map<String, Object> body,
                             @RequestAttribute("loginUserId") String loginUserId) {
        return chatService.updatePin(body.get("msgId"), text(body.get("pinYn")), loginUserId);
    }

    /** 메시지 삭제 (시스템 관리자만) */
    @DeleteMapping("/message")
    public BaseMap deleteMessage(@RequestBody Map<String, Object> body,
                                 @RequestAttribute("loginUserId") String loginUserId) {
        return chatService.deleteMessage(body.get("msgId"), loginUserId);
    }

    /* ───── 표준 조회 ───── */

    @GetMapping("/std/similar")
    public List<BaseMap> getSimilarList(@RequestParam String keyword, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return chatBotService.getSimilarList(keyword, utilProject.require(projectId));
    }

    @GetMapping("/std/suggest")
    public BaseMap getSuggestList(@RequestParam(defaultValue = "") String keyword, @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return chatBotService.getSuggestList(keyword, projectId);
    }

    /* ───── 신청 (UID_DST_CHT_003) ───── */

    @GetMapping("/request")
    public BaseMap getRequest(@RequestParam Long reqSn,
                              @RequestAttribute("loginUserId") String loginUserId) {
        return stdRequestService.getRequest(reqSn, loginUserId);
    }

    @PutMapping("/request/draft")
    public BaseMap updateDraft(@RequestBody Map<String, Object> body,
                               @RequestAttribute("loginUserId") String loginUserId) {
        return stdRequestService.updateDraft(body.get("reqSn"), list(body.get("items")), loginUserId);
    }

    @PostMapping("/request/submit")
    public BaseMap submitRequest(@RequestBody Map<String, Object> body,
                                 @RequestAttribute("loginUserId") String loginUserId) {
        return stdRequestService.submit(body.get("reqSn"), loginUserId);
    }

    @PostMapping("/request/cancel")
    public BaseMap cancelRequest(@RequestBody Map<String, Object> body,
                                 @RequestAttribute("loginUserId") String loginUserId) {
        return stdRequestService.cancel(body.get("reqSn"), loginUserId);
    }

    /* ───── 승인 처리 (UID_DST_CHT_005) ───── */

    @PostMapping("/approval/approve")
    public BaseMap approve(@RequestBody Map<String, Object> body,
                           @RequestAttribute("loginUserId") String loginUserId) {
        return stdRequestService.approve(body.get("reqSn"), list(body.get("items")), loginUserId);
    }

    @PostMapping("/approval/reject")
    public BaseMap reject(@RequestBody Map<String, Object> body,
                          @RequestAttribute("loginUserId") String loginUserId) {
        return stdRequestService.reject(body.get("reqSn"), text(body.get("reason")), loginUserId);
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static List<?> list(Object value) {
        return value instanceof List<?> list ? list : null;
    }
}
