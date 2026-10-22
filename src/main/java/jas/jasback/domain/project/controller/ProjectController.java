package jas.jasback.domain.project.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.domain.project.service.ProjectService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static jas.jasback.com.utilQuery.updateQuery;

@RestController
@RequiredArgsConstructor
@RequestMapping("/project")
public class ProjectController {
    private final ProjectService projectService;

    @GetMapping()
    public List<BaseMap> getProjectList(@QueryParam BaseMap body) {
        return projectService.selectProjectList(body);
    }

    @GetMapping("/detail")
    public BaseMap getProject(@QueryParam BaseMap body) {
        return projectService.selectProject(body);
    }

    @PostMapping()
    public BaseMap insertProject(@RequestBody BaseMap body) {
        return projectService.insertProject(body);
    }

    @PutMapping()
    public BaseMap updateProject(@RequestBody BaseMap body) {
        return projectService.updateProject(body);
    }

    @GetMapping("/session")
    public BaseMap getSessionProject(@QueryParam BaseMap body) {
        // 로그인한 사용자(JWT) 기준으로 내가 속한 프로젝트
        return projectService.getSessionProject((String) updateQuery(body).get("loginUserId"));
    }

    @GetMapping("/user")
    public List<BaseMap> getProjectUserList(@QueryParam BaseMap body) {
        return projectService.selectProjectUserList(body);
    }

    @PostMapping("/user")
    public BaseMap saveProjectUser(@RequestBody BaseMap body) {
        return projectService.saveProjectUser(body);
    }

    @DeleteMapping()
    public BaseMap deleteProject(@RequestBody BaseMap body) {
        return projectService.deleteProject(body);
    }
}
