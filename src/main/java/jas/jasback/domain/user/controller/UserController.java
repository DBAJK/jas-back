package jas.jasback.domain.user.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
public class UserController {
    private final UserService userService;

    @PostMapping("/login")
    public BaseMap login(@RequestBody BaseMap body) {
        BaseMap result = userService.userLogin(body);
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
