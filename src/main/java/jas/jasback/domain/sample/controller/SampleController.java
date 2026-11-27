package jas.jasback.domain.sample.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.com.utilMenuAuth;
import jas.jasback.domain.sample.service.SampleService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 샘플 게시판. 로그인한 누구나 등록 · 수정 · 삭제할 수 있던 것을 메뉴 권한으로 막는다 (보안 점검 L4).
 * 지금은 admin 에게만 샘플 게시판 메뉴 권한이 있다. 쓰지 않게 되면 화면(views/sample)과 함께 지운다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/sample/board")
public class SampleController {
    private static final String[] MENUS = {"/sample/SampleBoard", "/sample/BoardDetail", "/sample/BoardCreate"};

    private final SampleService sampleService;
    private final utilMenuAuth menuAuth;

    @GetMapping()
    public List<BaseMap> getSampleBoardList(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "R", MENUS);
        return sampleService.getSampleBoardList(body);
    }

    @GetMapping("/detail")
    public BaseMap getSampleBoardDetail(@QueryParam BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "R", MENUS);
        return sampleService.getSampleBoardDetail(body);
    }

    @PutMapping()
    public BaseMap updateSampleBoard(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "U", MENUS);
        return sampleService.updateSampleBoard(body);
    }

    @PostMapping()
    public BaseMap insertSampleBoard(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "C", MENUS);
        return sampleService.insertSampleBoard(body);
    }

    @DeleteMapping()
    public BaseMap deleteSampleBoard(@RequestBody BaseMap body, @RequestAttribute("loginUserId") String loginUserId) {
        menuAuth.require(loginUserId, "D", MENUS);
        return sampleService.deleteSampleBoard(body);
    }
}
