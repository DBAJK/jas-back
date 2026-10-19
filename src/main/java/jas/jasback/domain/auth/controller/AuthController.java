package jas.jasback.domain.auth.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/system/auth")
public class AuthController {
    private final AuthService authService;

    @GetMapping()
    public List<BaseMap> getAuthList(@QueryParam BaseMap body) {
        return authService.selectAuthList(body);
    }

    @PostMapping()
    public BaseMap saveAuth(@RequestBody BaseMap body) {
        return authService.saveAuth(body);
    }

    @GetMapping("/menu")
    public List<BaseMap> getMenuAuthList(@QueryParam BaseMap body) {
        return authService.selectMenuAuthList(body);
    }

    @PostMapping("/menu")
    public BaseMap saveMenuAuth(@RequestBody BaseMap body) {
        return authService.saveMenuAuth(body);
    }
}
