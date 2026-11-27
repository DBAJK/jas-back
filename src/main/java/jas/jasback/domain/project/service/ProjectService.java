package jas.jasback.domain.project.service;

import jas.jasback.com.BaseMap;
import jas.jasback.com.utilMenuAuth;
import jas.jasback.domain.chat.service.ChatService;
import jas.jasback.domain.project.dao.ProjectDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static jas.jasback.com.utilQuery.updateQuery;

@Service
@RequiredArgsConstructor
public class ProjectService {
    private static final List<String> PRJ_AUTH = List.of("MNGR", "USER");
    private static final String PROJECT_DETAIL = "/project/ProjectDetail";
    private static final String PROJECT_MANAGE = "/project/ProjectManage";
    private final ProjectDao projectDao;
    private final utilMenuAuth menuAuth;
    private final ChatService chatService;

    // 전체 프로젝트 목록 · 상세는 프로젝트 관리 화면의 조회 권한(R)이 있어야 한다. 내 프로젝트는 getSessionProject
    public List<BaseMap> selectProjectList(BaseMap body) {
        menuAuth.require(updateQuery(body).getString("loginUserId"), "R", PROJECT_MANAGE, PROJECT_DETAIL);
        return projectDao.selectProjectList(body);
    }

    public BaseMap selectProject(BaseMap body) {
        menuAuth.require(updateQuery(body).getString("loginUserId"), "R", PROJECT_MANAGE, PROJECT_DETAIL);
        BaseMap res = projectDao.selectProject(body);
        return res == null ? new BaseMap() : res;
    }

    @Transactional
    public BaseMap insertProject(BaseMap body) {
        BaseMap project = normalize(body);
        validate(project);
        BaseMap query = updateQuery(project);
        // 프로젝트 등록 · 수정 · 삭제도 참여자 저장과 같이 프로젝트 상세 화면의 메뉴 권한(C · U · D)을 서버에서 본다
        menuAuth.require(query.getString("loginUserId"), "C", PROJECT_DETAIL);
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
        BaseMap query = updateQuery(project);
        menuAuth.require(query.getString("loginUserId"), "U", PROJECT_DETAIL);
        return new BaseMap().set("res", projectDao.updateProject(query));
    }

    @Transactional
    public BaseMap deleteProject(BaseMap body) {
        BaseMap project = new BaseMap().set("projectId", text(body, "projectId"));
        if (project.get("projectId") == null) {
            throw new IllegalArgumentException("프로젝트가 존재하지 않습니다.");
        }
        BaseMap query = updateQuery(project);
        menuAuth.require(query.getString("loginUserId"), "D", PROJECT_DETAIL);
        int res = projectDao.deleteProject(query);
        chatService.closeProjectChannels(project.get("projectId"));
        return new BaseMap().set("res", res);
    }

    // 로그인 응답 / 세션 갱신용 : { projectList : [{ projectId, projectNm, statusCd }] } (내가 속한 프로젝트)
    public BaseMap getSessionProject(String userId) {
        return new BaseMap().set("projectList", projectDao.selectMyProjectList(new BaseMap().set("userId", userId)));
    }

    // 참여자 목록 : 프로젝트 상세 조회 권한(R)이 있거나, 그 프로젝트에 속한 사용자(채팅 @멘션 목록, DB관리자는 모든 프로젝트)
    public List<BaseMap> selectProjectUserList(BaseMap body) {
        String loginUserId = updateQuery(body).getString("loginUserId");
        Integer projectId;
        try {
            projectId = Integer.valueOf(text(body, "projectId"));
        } catch (NumberFormatException | NullPointerException e) {
            throw new IllegalArgumentException("프로젝트 정보가 올바르지 않습니다.");
        }
        if (projectDao.countProjectAccess(new BaseMap().set("userId", loginUserId).set("projectId", projectId)) == 0) {
            menuAuth.require(loginUserId, "R", PROJECT_DETAIL);
        }
        return projectDao.selectProjectUserList(body);
    }

    // 접근 가능 사용자 저장 : 삭제 → 등록 (이미 등록된 사용자는 건너뜀) → 프로젝트 권한 수정
    // 프로젝트 권한 : MNGR 표준관리자 (승인 · 반려, 표준사전 바로 수정) / USER 사용자
    @Transactional
    public BaseMap saveProjectUser(BaseMap body) {
        if (text(body, "projectId") == null) {
            throw new IllegalArgumentException("프로젝트가 존재하지 않습니다.");
        }

        BaseMap query = updateQuery(body);
        // 표준관리자 지정은 승인 권한을 주는 일이라 서버에서도 메뉴 권한을 본다 (추가 C · 권한 변경 U · 삭제 D)
        String loginUserId = query.getString("loginUserId");
        if (hasRows(body, "addRows")) menuAuth.require(loginUserId, "C", PROJECT_DETAIL);
        if (hasRows(body, "updRows")) menuAuth.require(loginUserId, "U", PROJECT_DETAIL);
        if (hasRows(body, "delRows")) menuAuth.require(loginUserId, "D", PROJECT_DETAIL);
        query.set("addRows", userRows(body.get("addRows")));
        List<BaseMap> updRows = userRows(body.get("updRows"));
        int deleteResult = 0;
        int insertResult = 0;
        int updateResult = 0;

        if (hasRows(body, "delRows")) deleteResult = projectDao.deleteProjectUser(query);
        if (hasRows(body, "addRows")) insertResult = projectDao.insertProjectUser(query);
        for (BaseMap row : updRows) {
            updateResult += projectDao.updateProjectUserAuth(row.set("projectId", query.get("projectId")));
        }

        return new BaseMap()
                .set("insertResult", insertResult)
                .set("updateResult", updateResult)
                .set("deleteResult", deleteResult);
    }

    private List<BaseMap> userRows(Object rows) {
        if (!(rows instanceof List<?> list)) return List.of();
        return list.stream().map((row) -> {
            Map<?, ?> map = (Map<?, ?>) row;
            String auth = map.get("prjAuthCd") == null || map.get("prjAuthCd").toString().isBlank()
                    ? "USER" : map.get("prjAuthCd").toString();
            if (!PRJ_AUTH.contains(auth)) {
                throw new IllegalArgumentException("프로젝트 권한 값이 올바르지 않습니다.");
            }
            return new BaseMap().set("userId", map.get("userId")).set("prjAuthCd", auth);
        }).toList();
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
