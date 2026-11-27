package jas.jasback.domain.auth.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.auth.dao.AuthDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static jas.jasback.com.utilQuery.updateQuery;

@Service
@RequiredArgsConstructor
public class AuthService {
    private static final List<String> SYSTEM_AUTH = List.of("admin", "dbadmin", "user");

    private final AuthDao authDao;

    public List<BaseMap> selectAuthList(BaseMap body) {
        return authDao.selectAuthList(body);
    }

    // 삭제 → 수정 → 등록 순서 (삭제 후 같은 권한ID 를 다시 등록해도 PK 충돌이 나지 않도록)
    @Transactional
    public BaseMap saveAuth(BaseMap body) {
        BaseMap query = updateQuery(body);
        int deleteResult = 0;
        int updateResult = 0;
        int insertResult = 0;

        // admin · dbadmin · user 는 서버 코드가 이름으로 쓰는 권한이라 지울 수 없고, admin 은 미사용으로 바꿀 수 없다
        for (Object row : rows(body, "delRows")) {
            if (row instanceof Map<?, ?> map && map.get("authId") != null && SYSTEM_AUTH.contains(map.get("authId").toString())) {
                throw new IllegalArgumentException("기본 권한(" + map.get("authId") + ")은 삭제할 수 없습니다.");
            }
        }
        for (Object row : rows(body, "updRows")) {
            if (row instanceof Map<?, ?> map && "admin".equals(String.valueOf(map.get("authId"))) && "N".equals(String.valueOf(map.get("useYn")))) {
                throw new IllegalArgumentException("시스템 관리자 권한(admin)은 미사용으로 바꿀 수 없습니다.");
            }
        }

        if (hasRows(body, "delRows")) deleteResult = authDao.deleteAuth(query);
        if (hasRows(body, "updRows")) updateResult = authDao.updateAuth(query);
        if (hasRows(body, "addRows")) insertResult = authDao.insertAuth(query);

        return new BaseMap()
            .set("insertResult", insertResult)
            .set("deleteResult", deleteResult)
            .set("updateResult", updateResult);
    }

    public List<BaseMap> selectMenuAuthList(BaseMap body) {
        return authDao.selectMenuAuthList(body);
    }

    // 변경된 메뉴(updRows)만 받아서 저장한다. 모두 N 이 된 행은 정리
    @Transactional
    public BaseMap saveMenuAuth(BaseMap body) {
        BaseMap query = updateQuery(body);
        int saveResult = 0;

        if (hasRows(body, "updRows")) {
            saveResult = authDao.upsertMenuAuth(query);
            authDao.deleteEmptyMenuAuth(query);
        }

        return new BaseMap().set("saveResult", saveResult);
    }

    private List<?> rows(BaseMap body, String key) {
        return body.get(key) instanceof List<?> rows ? rows : List.of();
    }

    private boolean hasRows(BaseMap body, String key) {
        return body.get(key) instanceof List<?> rows && !rows.isEmpty();
    }
}
