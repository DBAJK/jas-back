package jas.jasback.com;

/**
 * 표준사전은 프로젝트마다 다르다. 사전을 읽고 쓰는 API 는 선택한 프로젝트(X-Project-Id)가 있어야 한다.
 */
public class utilProject {
    public static Integer require(Integer projectId) {
        if (projectId == null) {
            throw new IllegalStateException("상단에서 프로젝트를 선택해 주세요.");
        }
        return projectId;
    }
}
