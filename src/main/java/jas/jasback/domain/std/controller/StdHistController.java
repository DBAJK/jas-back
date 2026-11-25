package jas.jasback.domain.std.controller;

import jas.jasback.com.BaseMap;
import jas.jasback.com.annotation.QueryParam;
import jas.jasback.com.utilProject;
import jas.jasback.domain.std.service.StdHistService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 표준 변경 이력 : 변경 이력 조회 · 변경 상세 · 처리 이력 (조회 전용)
 * 선택한 프로젝트(X-Project-Id) 의 확정 영역(T_JS_STD_*) 차수와 채팅 신청(T_STD_REQ) 처리 결과를 본다
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/std/hist")
public class StdHistController {
    private final StdHistService stdHistService;

    @GetMapping
    public List<BaseMap> getHistList(@QueryParam BaseMap body,
                                     @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdHistService.getHistList(body, utilProject.require(projectId));
    }

    @GetMapping("/excel")
    public ResponseEntity<byte[]> excel(@QueryParam BaseMap body,
                                        @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return xlsxResponse("표준_변경이력_" + LocalDate.now() + ".xlsx", stdHistService.excel(body, utilProject.require(projectId)));
    }

    // 변경 상세 : 이력번호(HIS-W-W0114-2) 로 찾는다
    @GetMapping("/detail")
    public BaseMap getHistDetail(@RequestParam String histNo,
                                 @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdHistService.getHistDetail(histNo, utilProject.require(projectId));
    }

    /* ───── 처리 이력 ───── */

    @GetMapping("/prcs")
    public List<BaseMap> getPrcsList(@QueryParam BaseMap body,
                                     @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdHistService.getPrcsList(body, utilProject.require(projectId));
    }

    @GetMapping("/prcs/excel")
    public ResponseEntity<byte[]> prcsExcel(@QueryParam BaseMap body,
                                            @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return xlsxResponse("표준_처리이력_" + LocalDate.now() + ".xlsx", stdHistService.prcsExcel(body, utilProject.require(projectId)));
    }

    @GetMapping("/prcs/item")
    public BaseMap getPrcsDetail(@RequestParam Long reqSn,
                                 @RequestAttribute(value = "projectId", required = false) Integer projectId) {
        return stdHistService.getPrcsDetail(reqSn, utilProject.require(projectId));
    }

    private static ResponseEntity<byte[]> xlsxResponse(String fileNm, byte[] body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileNm, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }
}
