package jas.jasback.domain.dashboard.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.dashboard.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 대시보드 : 프로젝트를 고르지 않아도 열린다 (그때는 내 알림만)
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/dashboard")
public class DashboardController {
    private final DashboardService dashboardService;

    @GetMapping
    public BaseMap getDashboard(@RequestAttribute("loginUserId") String loginUserId,
                                @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return dashboardService.getDashboard(loginUserId, projectId);
    }
}
