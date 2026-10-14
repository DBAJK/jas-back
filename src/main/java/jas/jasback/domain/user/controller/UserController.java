package jas.jasback.domain.user.controller;

import jas.jasback.com.BaseMap;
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

    @PostMapping("/join")
    public BaseMap insertUser(@RequestBody BaseMap body) {
        BaseMap result = userService.insertUser(body);
        return result;
    }
}
