package jas.jasback.domain.ntf.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.ntf.service.NtfService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 알림 (UID_DST_NTF_001) : 로그인 사용자 본인의 알림만. 프로젝트와 상관없이 모든 알림을 본다
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/ntf")
public class NtfController {
    private final NtfService ntfService;

    @GetMapping
    public List<BaseMap> getNtfList(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        return ntfService.getNtfList(body, loginUserId);
    }

    // 헤더 종 아이콘 배지
    @GetMapping("/unread")
    public BaseMap getUnreadCnt(@RequestAttribute("loginUserId") String loginUserId) {
        return ntfService.getUnreadCnt(loginUserId);
    }

    @PostMapping("/read")
    public BaseMap read(@RequestBody Map<String, Object> body, @RequestAttribute("loginUserId") String loginUserId) {
        return ntfService.read(body.get("ntfSn"), loginUserId);
    }

    @PostMapping("/read-all")
    public BaseMap readAll(@RequestBody Map<String, Object> body, @RequestAttribute("loginUserId") String loginUserId) {
        return ntfService.readAll(body, loginUserId);
    }

    @GetMapping("/set")
    public List<BaseMap> getSetList(@RequestAttribute("loginUserId") String loginUserId) {
        return ntfService.getSetList(loginUserId);
    }

    @PostMapping("/set")
    public List<BaseMap> saveSetList(@RequestBody Map<String, Object> body, @RequestAttribute("loginUserId") String loginUserId) {
        return ntfService.saveSetList(body, loginUserId);
    }
}
