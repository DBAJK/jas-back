package jas.jasback.domain.dashboard.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.chat.service.ChatAccessChecker;
import jas.jasback.domain.dashboard.dao.DashboardDao;
import jas.jasback.domain.ntf.service.NtfService;
import jas.jasback.domain.std.service.StdHistService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 대시보드 (/main/Home)
 *  - 알림은 프로젝트와 상관없이 내 알림
 *  - 나머지(표준 · 신청 · 변경 추이 · 점검)는 상단에서 선택한 프로젝트 기준. 프로젝트가 없으면 비워서 준다
 */
@Service
@RequiredArgsConstructor
public class DashboardService {
    private static final int RECENT_CNT = 5;

    private final DashboardDao dashboardDao;
    private final StdHistService stdHistService;
    private final NtfService ntfService;
    private final ChatAccessChecker chatAccessChecker;

    public BaseMap getDashboard(String userId, Integer projectId) {
        BaseMap result = new BaseMap()
                .set("unreadCnt", ntfService.getUnreadCnt(userId).get("unreadCnt"))
                .set("ntfList", head(ntfService.getNtfList(new BaseMap(), userId)));
        if (projectId == null) {
            return result.set("projectYn", "N");
        }

        boolean manager = chatAccessChecker.isManager(userId, projectId);
        BaseMap param = new BaseMap()
                .set("projectId", projectId)
                .set("userId", userId)
                .set("managerYn", manager ? "Y" : "N");
        return result
                .set("projectYn", "Y")
                .set("managerYn", manager ? "Y" : "N")
                .set("stdCnt", dashboardDao.getStdCnt(param))
                .set("reqSummary", dashboardDao.getReqSummary(param))
                .set("reqList", dashboardDao.getReqList(param))
                .set("dailyChgList", dashboardDao.getDailyChgList(param))
                .set("histList", head(stdHistService.getHistList(new BaseMap(), projectId)))
                .set("latestScan", dashboardDao.getLatestScan(param));
    }

    private static List<BaseMap> head(List<BaseMap> list) {
        return list.size() > RECENT_CNT ? List.copyOf(list.subList(0, RECENT_CNT)) : list;
    }
}
