package jas.jasback.domain.user.controller;

import jas.jasback.com.BaseMap;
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

    @GetMapping()
    public List<BaseMap> getUserList(@QueryParam BaseMap body) {
        return userService.selectUserList(body);
    }

    @PostMapping("/auth")
    public BaseMap saveUserAuth(@RequestBody BaseMap body) {
        return userService.saveUserAuth(body);
    }
}
