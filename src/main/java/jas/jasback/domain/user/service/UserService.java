package jas.jasback.domain.user.service;

import jas.jasback.com.BaseMap;
import jas.jasback.com.utilPassword;
import jas.jasback.com.security.LoginAttemptGuard;
import jas.jasback.com.security.jwt.JwtUtil;
import jas.jasback.domain.code.service.CodeService;
import jas.jasback.domain.menu.service.MenuService;
import jas.jasback.domain.project.service.ProjectService;
import jas.jasback.domain.user.dao.UserDao;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static jas.jasback.com.utilQuery.updateQuery;


@Service
@RequiredArgsConstructor
public class UserService {
    private final UserDao userDao;
    private final MenuService menuService;
    private final CodeService codeService;
    private final ProjectService projectService;
    private final JwtUtil jwtProvider;
    private final LoginAttemptGuard loginAttemptGuard;

    // 가입 입력 규칙 (가입 · 비밀번호 변경 공통)
    private static final Pattern USER_ID = Pattern.compile("^[A-Za-z0-9_]{3,20}$");
    private static final int PASSWORD_MIN = 8;
    private static final int PASSWORD_MAX = 64;

    public BaseMap userLogin(BaseMap body, String ip) {
        String loginId = str(body.get("id"));
        loginAttemptGuard.check(loginId, ip);
        BaseMap res = new BaseMap();
        // 아이디로 읽고 비밀번호는 BCrypt(예전 평문 값 포함)로 비교한다. 비밀번호는 응답에 싣지 않는다
        BaseMap user = userDao.selectLoginUser(body);
        BaseMap userInfo = new BaseMap();   // 아이디 · 비밀번호 불일치 : flag false
        // 없는 아이디도 해시 비교를 한 번 해서 응답 시간으로 아이디 존재를 알 수 없게 한다 (보안 점검 N4)
        String stored = user == null ? null : str(user.get("userPwd"));
        boolean matched = utilPassword.matches(str(body.get("password")), stored != null && !stored.isEmpty() ? stored : utilPassword.DUMMY_HASH)
                && user != null && stored != null && !stored.isEmpty();
        if (matched) {
            user.remove("userPwd");
            userInfo = user;
            loginAttemptGuard.success(loginId, ip);
        } else {
            loginAttemptGuard.fail(loginId, ip);
        }
        // 가입 승인제 : 시스템 권한(AUTH_ID)이 없는 사용자는 관리자가 사용자 관리에서 권한을 주기 전까지 로그인할 수 없다
        if (!userInfo.isEmpty() && (userInfo.get("authId") == null || userInfo.getString("authId").isBlank())) {
            throw new IllegalStateException("관리자 승인 대기 중인 계정입니다. 관리자가 권한을 주면 로그인할 수 있습니다.");
        }
        if (!userInfo.isEmpty()) {
            String token = jwtProvider.createToken(userInfo.getString("userId"));
            res.set("token", token);
            // 사용자의 권한이 조회 가능한 메뉴만 내려준다
            res.putAll(menuService.getSessionMenu(new BaseMap().set("userId", userInfo.getString("userId"))));
            res.putAll(codeService.getSessionCode());
            res.putAll(projectService.getSessionProject(userInfo.getString("userId")));
        }
        res.set("flag", !userInfo.isEmpty());
        res.set("userInfo", userInfo);
        return res;
    }

    public List<BaseMap> toTree(List<BaseMap> list) {
        Map<String, BaseMap> menuMap = list.stream()
                .collect(Collectors.toMap(m -> m.get("menuId").toString(), m -> m));

        for (BaseMap menu : list) {
            menu.remove("childrows");
        }

        List<BaseMap> treeList = new ArrayList<>();

        for (BaseMap menu : list) {
            String upperMenuId = menu.getString("upperMenuId");

            if (upperMenuId == null || "0".equals(upperMenuId) || !menuMap.containsKey(upperMenuId)) {
                treeList.add(menu);
            } else {
                BaseMap parent = menuMap.get(upperMenuId);
                List<BaseMap> children = (List<BaseMap>) parent.get("childrows");
                if (children == null) {
                    children = new ArrayList<>();
                    parent.put("childrows", children);
                }
                children.add(menu);
            }
        }

        return treeList;
    }

    public BaseMap getMyInfo(BaseMap body) {
        BaseMap res = userDao.selectMyInfo(updateQuery(body));
        return res == null ? new BaseMap() : res;
    }

    @Transactional
    public BaseMap updateMyInfo(BaseMap body) {
        Object userNm = body.get("userNm");
        if (userNm == null || userNm.toString().isBlank()) {
            throw new IllegalArgumentException("이름을 입력해 주세요.");
        }
        if (userNm.toString().trim().length() > 50) {
            throw new IllegalArgumentException("이름은 50자 이내로 입력해 주세요.");
        }

        BaseMap query = updateQuery(new BaseMap().set("userNm", userNm.toString().trim()));
        return new BaseMap().set("res", userDao.updateMyInfo(query));
    }

    // 현재 비밀번호를 확인하고 새 비밀번호는 BCrypt 해시로 저장한다
    @Transactional
    public BaseMap updateMyPassword(BaseMap body) {
        Object currentPassword = body.get("currentPassword");
        Object newPassword = body.get("newPassword");
        if (currentPassword == null || currentPassword.toString().isEmpty()) {
            throw new IllegalArgumentException("현재 비밀번호를 입력해 주세요.");
        }
        if (newPassword == null || newPassword.toString().isBlank()) {
            throw new IllegalArgumentException("새 비밀번호를 입력해 주세요.");
        }
        validatePassword(newPassword.toString());
        if (currentPassword.equals(newPassword)) {
            throw new IllegalArgumentException("현재 비밀번호와 다른 비밀번호를 입력해 주세요.");
        }

        BaseMap query = updateQuery(new BaseMap());
        BaseMap user = userDao.selectLoginUser(new BaseMap().set("id", query.getString("loginUserId")));
        if (user == null || !utilPassword.matches(currentPassword.toString(), str(user.get("userPwd")))) {
            throw new IllegalArgumentException("현재 비밀번호가 올바르지 않습니다.");
        }
        int res = userDao.updateMyPassword(query.set("newPassword", utilPassword.hash(newPassword.toString())));
        return new BaseMap().set("res", res);
    }

    public List<BaseMap> selectUserList(BaseMap body) {
        return userDao.selectUserList(body);
    }

    // 사용자 관리 : 변경된 사용자(updRows)의 권한만 저장 (시스템 관리자만 : SystemAdminInterceptor)
    //  - 자기 자신의 권한은 바꿀 수 없다 (실수로 관리자 권한을 잃지 않도록)
    //  - 권한은 T_AUTH 에 있는 값이나 빈 값(권한 해제)만
    //  - 저장 뒤 시스템 관리자가 한 명도 없으면 되돌린다
    @Transactional
    public BaseMap saveUserAuth(BaseMap body) {
        BaseMap query = updateQuery(body);
        int updateResult = 0;

        if (body.get("updRows") instanceof List<?> rows && !rows.isEmpty()) {
            String loginUserId = query.getString("loginUserId");
            List<String> authIds = userDao.selectAuthIdList();
            for (Object row : rows) {
                if (!(row instanceof Map<?, ?> map) || map.get("userId") == null) {
                    throw new IllegalArgumentException("사용자 정보가 올바르지 않습니다.");
                }
                if (map.get("userId").toString().equals(loginUserId)) {
                    throw new IllegalArgumentException("자기 자신의 권한은 바꿀 수 없습니다.");
                }
                Object authId = map.get("authId");
                if (authId != null && !authId.toString().isEmpty() && !authIds.contains(authId.toString())) {
                    throw new IllegalArgumentException("권한 값이 올바르지 않습니다. (" + authId + ")");
                }
            }
            updateResult = userDao.updateUserAuth(query);
            if (userDao.countSysAdmin() == 0) {
                throw new IllegalStateException("시스템 관리자가 한 명은 있어야 합니다.");
            }
        }

        return new BaseMap().set("updateResult", updateResult);
    }

    // 회원가입 : 권한 없이(AUTH_ID NULL) 만든다. 관리자가 사용자 관리에서 권한을 주면 로그인할 수 있다 (userLogin)
    public BaseMap insertUser(BaseMap body) {
        String id = body.get("id") == null ? "" : body.get("id").toString().trim();
        String userNm = body.get("userNm") == null ? "" : body.get("userNm").toString().trim();
        String password = body.get("password") == null ? "" : body.get("password").toString();
        if (!USER_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("아이디는 영문 · 숫자 · 밑줄(_) 3~20자로 입력해 주세요.");
        }
        if (userNm.isEmpty() || userNm.length() > 50) {
            throw new IllegalArgumentException("이름은 1~50자로 입력해 주세요.");
        }
        validatePassword(password);
        body.set("id", id).set("userNm", userNm).set("password", utilPassword.hash(password));

        BaseMap result = new BaseMap();

        int checkIdYn = userDao.getUserCheckIdYn(body);
        result.set("checkIdYn", checkIdYn);

        if(checkIdYn == 0) {
            int joinYn = userDao.insertUser(body);
            result.set("joinYn", joinYn);
        }

        return result;
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }

    private static void validatePassword(String password) {
        if (password.length() < PASSWORD_MIN || password.length() > PASSWORD_MAX) {
            throw new IllegalArgumentException("비밀번호는 " + PASSWORD_MIN + "~" + PASSWORD_MAX + "자로 입력해 주세요.");
        }
        if (!password.matches(".*[A-Za-z].*") || !password.matches(".*[0-9].*")) {
            throw new IllegalArgumentException("비밀번호에는 영문과 숫자를 함께 넣어 주세요.");
        }
    }
}
