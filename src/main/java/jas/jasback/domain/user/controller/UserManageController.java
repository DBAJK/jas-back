package jas.jasback.domain.user.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.utilMenuAuth;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/system/user")
public class UserManageController {
    private final UserService userService;
    private final utilMenuAuth menuAuth;

    // 사용자 목록 : 사용자 관리 · 프로젝트 상세(참여자 추가) 화면의 조회 권한(R)이 있어야 한다
    @GetMapping()
    public List<BaseMap> getUserList(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "R", "/system/UserManage", "/project/ProjectDetail");
        return userService.selectUserList(body);
    }

    @PostMapping("/auth")
    public BaseMap saveUserAuth(@RequestBody BaseMap body) {
        return userService.saveUserAuth(body);
    }
}
