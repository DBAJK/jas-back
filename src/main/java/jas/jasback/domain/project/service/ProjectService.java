package jas.jasback.domain.project.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.service.ChatService;
import jas.jasback.domain.project.dao.ProjectDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static jas.jasback.com.utilQuery.updateQuery;

@Service
@RequiredArgsConstructor
public class ProjectService {
    private final ProjectDao projectDao;
    private final ChatService chatService;

    public List<BaseMap> selectProjectList(BaseMap body) {
        return projectDao.selectProjectList(body);
    }

    public BaseMap selectProject(BaseMap body) {
        BaseMap res = projectDao.selectProject(body);
        return res == null ? new BaseMap() : res;
    }

    @Transactional
    public BaseMap insertProject(BaseMap body) {
        BaseMap project = normalize(body);
        validate(project);
        BaseMap query = updateQuery(project);
        int res = projectDao.insertProject(query);
        // 채팅은 프로젝트마다 다르다 : 협의 · 승인 채널을 함께 만든다 (표준봇 DM 은 사용자가 처음 들어올 때)
        chatService.createProjectChannels(query.get("projectId"), query.getString("loginUserId"));
        return new BaseMap().set("res", res).set("projectId", query.get("projectId"));
    }

    @Transactional
    public BaseMap updateProject(BaseMap body) {
        BaseMap project = normalize(body);
        if (project.get("projectId") == null) {
            throw new IllegalArgumentException("프로젝트가 존재하지 않습니다.");
        }
        validate(project);
        return new BaseMap().set("res", projectDao.updateProject(updateQuery(project)));
    }

    @Transactional
    public BaseMap deleteProject(BaseMap body) {
        BaseMap project = new BaseMap().set("projectId", text(body, "projectId"));
        if (project.get("projectId") == null) {
            throw new IllegalArgumentException("프로젝트가 존재하지 않습니다.");
        }
        int res = projectDao.deleteProject(updateQuery(project));
        chatService.closeProjectChannels(project.get("projectId"));
        return new BaseMap().set("res", res);
    }

    // 로그인 응답 / 세션 갱신용 : { projectList : [{ projectId, projectNm, statusCd }] } (내가 속한 프로젝트)
    public BaseMap getSessionProject(String userId) {
        return new BaseMap().set("projectList", projectDao.selectMyProjectList(new BaseMap().set("userId", userId)));
    }

    public List<BaseMap> selectProjectUserList(BaseMap body) {
        return projectDao.selectProjectUserList(body);
    }

    // 접근 가능 사용자 저장 : 삭제 → 등록 (이미 등록된 사용자는 건너뜀)
    @Transactional
    public BaseMap saveProjectUser(BaseMap body) {
        if (text(body, "projectId") == null) {
            throw new IllegalArgumentException("프로젝트가 존재하지 않습니다.");
        }

        BaseMap query = updateQuery(body);
        int deleteResult = 0;
        int insertResult = 0;

        if (hasRows(body, "delRows")) deleteResult = projectDao.deleteProjectUser(query);
        if (hasRows(body, "addRows")) insertResult = projectDao.insertProjectUser(query);

        return new BaseMap()
                .set("insertResult", insertResult)
                .set("deleteResult", deleteResult);
    }

    private boolean hasRows(BaseMap body, String key) {
        return body.get(key) instanceof List<?> rows && !rows.isEmpty();
    }

    private void validate(BaseMap project) {
        if (project.get("projectNm") == null) {
            throw new IllegalArgumentException("프로젝트명을 입력해 주세요.");
        }
        if (project.get("projectNm").toString().length() > 200) {
            throw new IllegalArgumentException("프로젝트명은 200자 이내로 입력해 주세요.");
        }
        // 상태는 공통코드(PROJECT_STATUS) 값이므로 허용 목록을 코드에 두지 않고 입력 여부만 검사한다
        if (project.get("statusCd") == null) {
            throw new IllegalArgumentException("상태를 선택해 주세요.");
        }
    }

    // 화면에서 넘어온 값 정리 : 빈 문자열은 NULL
    private BaseMap normalize(BaseMap body) {
        return new BaseMap()
                .set("projectId", text(body, "projectId"))
                .set("projectNm", text(body, "projectNm"))
                .set("projectDc", text(body, "projectDc"))
                .set("statusCd", text(body, "statusCd"));
    }

    private String text(BaseMap body, String key) {
        Object value = body.get(key);
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        return value.toString().trim();
    }
}
