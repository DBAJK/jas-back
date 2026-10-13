package jas.jasback.domain.menu.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.menu.service.MenuService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/system/menu")
public class MenuController {
    private final MenuService menuService;

    @GetMapping()
    public List<BaseMap> getMenuManageList(@QueryParam BaseMap body) {
        List<BaseMap> result = menuService.getMenuManageList(body);
        return result;
    }

    @GetMapping("/session")
    public BaseMap getSessionMenu(@QueryParam BaseMap body) {
        BaseMap result = menuService.getSessionMenu(body);
        return result;
    }

    @PostMapping()
    public BaseMap insertMenu(@RequestBody BaseMap body) {
        BaseMap result = menuService.insertMenu(body);
        return result;
    }

    @PutMapping()
    public BaseMap updateMenu(@RequestBody BaseMap body) {
        BaseMap result = menuService.updateMenu(body);
        return result;
    }

    @DeleteMapping()
    public BaseMap deleteMenu(@RequestBody BaseMap body) {
        BaseMap result = menuService.deleteMenu(body);
        return result;
    }

    @PutMapping("/ord")
    public BaseMap moveMenu(@RequestBody BaseMap body) {
        BaseMap result = menuService.moveMenu(body);
        return result;
    }
}
