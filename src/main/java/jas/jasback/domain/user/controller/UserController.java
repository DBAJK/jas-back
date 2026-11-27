package jas.jasback.domain.user.controller;

import jakarta.servlet.http.HttpServletRequest;
import jas.jasback.com.BaseMap;
import jas.jasback.com.security.ClientIpResolver;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class UserController {
    private final UserService userService;
    private final ClientIpResolver clientIpResolver;

    @PostMapping("/login")
    public BaseMap login(@RequestBody BaseMap body, HttpServletRequest request) {
        // 로그인 실패 제한은 아이디 + 접속 IP 기준 (LoginAttemptGuard). 프록시 뒤라면 jas.security.trusted-proxies (ClientIpResolver)
        BaseMap result = userService.userLogin(body, clientIpResolver.resolve(request));
        return result;
    }

    @GetMapping("/me")
    public BaseMap getMyInfo(@QueryParam BaseMap body) {
        return userService.getMyInfo(body);
    }

    @PutMapping("/me")
    public BaseMap updateMyInfo(@RequestBody BaseMap body) {
        return userService.updateMyInfo(body);
    }

    @PutMapping("/password")
    public BaseMap updateMyPassword(@RequestBody BaseMap body) {
        return userService.updateMyPassword(body);
    }

    @PostMapping("/join")
    public BaseMap insertUser(@RequestBody BaseMap body) {
        BaseMap result = userService.insertUser(body);
        return result;
    }
}
