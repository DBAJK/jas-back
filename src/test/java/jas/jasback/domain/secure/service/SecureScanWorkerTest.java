package jas.jasback.domain.secure.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.secure.dao.SecureDao;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/**
 * 시큐어코딩 line rule 점검 (DB 없이 DAO 를 흉내 내 실행)
 */
class SecureScanWorkerTest {
    private static final String SQL_RULE = "(executeQuery|executeUpdate|execute|prepareStatement)\\s*\\(\\s*\"[^\"]*\"\\s*\\+";
    private static final String SECRET_RULE = "(?i)(password|passwd|pwd|secret|api[_-]?key|token)\\s*[:=]\\s*[\"']?[^\\s\"'$#{}]{4,}";

    private SecureDao mockDao(List<String> fpKeys) {
        SecureDao dao = mock(SecureDao.class);
        when(dao.getRuleList(any())).thenReturn(List.of(
                rule("SQL-001", SQL_RULE, "java,jsp", "FIX", "N"),
                rule("SECRET-001", SECRET_RULE, "java,properties", "FIX", "Y")));
        when(dao.getFpKeyList(any())).thenReturn(fpKeys);
        return dao;
    }

    private static BaseMap rule(String id, String pattern, String exts, String actionSe, String maskYn) {
        return new BaseMap().set("ruleId", id).set("pattern", pattern).set("fileExts", exts)
                .set("actionSe", actionSe).set("maskYn", maskYn);
    }

    private static Path zip(Charset nameCharset, String[]... files) throws IOException {
        Path path = Files.createTempFile("secure-test-", ".zip");
        try (OutputStream out = Files.newOutputStream(path); ZipOutputStream zip = new ZipOutputStream(out, nameCharset)) {
            for (String[] file : files) {
                zip.putNextEntry(new ZipEntry(file[0]));
                zip.write(file[1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return path;
    }

    @SuppressWarnings("unchecked")
    private static List<BaseMap> findings(SecureDao dao) {
        ArgumentCaptor<List<BaseMap>> captor = ArgumentCaptor.forClass(List.class);
        verify(dao, atLeast(0)).insertFindingList(captor.capture());
        List<BaseMap> all = new ArrayList<>();
        captor.getAllValues().forEach(all::addAll);
        return all;
    }

    @Test
    void 확장자별_룰_적용과_비밀값_가리기() throws IOException {
        SecureDao dao = mockDao(List.of());
        Path path = zip(StandardCharsets.UTF_8,
                new String[]{"src/UserDao.java", "class A {\n  stmt.executeQuery(\"select * from t where id=\" + id);\n  String password = \"hunter22\";\n}"},
                new String[]{"conf/app.properties", "db.password=SuperSecret1\n"},
                new String[]{"README.md", "password=notscanned"});

        new SecureScanWorker(dao).run(1L, 1, path, Set.of("java", "properties"));

        List<BaseMap> list = findings(dao);
        assertEquals(3, list.size());
        assertEquals("SQL-001", list.get(0).get("ruleId"));
        assertEquals(2, list.get(0).get("lineNo"));
        BaseMap secret = list.get(2);
        assertEquals("conf/app.properties", secret.get("filePath"));
        assertEquals("db.password=Su****", secret.get("lineCn"));
        assertFalse(list.stream().anyMatch(f -> "README.md".equals(f.get("filePath"))));
        verify(dao).updateScanStatus(argThat(m -> "DONE".equals(m.get("sttsCd")) && Integer.valueOf(2).equals(m.get("fileCnt"))));
        assertFalse(Files.exists(path), "점검이 끝나면 임시 ZIP 을 지운다");
    }

    @Test
    void 오탐으로_등록한_탐지는_자동_오탐() throws IOException {
        String line = "stmt.executeQuery(\"select 1 \" + x);";
        SecureDao dao = mockDao(List.of("SQL-001|A.java|" + SecureScanWorker.sha256(line)));
        Path path = zip(StandardCharsets.UTF_8, new String[]{"A.java", "  " + line + "\n" + line + " // copy"});

        new SecureScanWorker(dao).run(2L, 1, path, Set.of("java"));

        List<BaseMap> list = findings(dao);
        assertEquals("Y", list.get(0).get("fpYn"));
        assertEquals("N", list.get(1).get("fpYn"));
    }

    @Test
    void 윈도우_한글_파일명_ZIP() throws IOException {
        SecureDao dao = mockDao(List.of());
        Path path = zip(Charset.forName("MS949"), new String[]{"소스/설정.properties", "token=abcd1234"});

        new SecureScanWorker(dao).run(3L, 1, path, Set.of("properties"));

        assertEquals("소스/설정.properties", findings(dao).get(0).get("filePath"));
    }

    @Test
    void ZIP_이_아니면_실패() throws IOException {
        SecureDao dao = mockDao(List.of());
        Path path = Files.createTempFile("secure-test-", ".zip");
        Files.writeString(path, "not a zip");

        new SecureScanWorker(dao).run(4L, 1, path, Set.of("java"));

        verify(dao).updateScanStatus(argThat(m -> "FAIL".equals(m.get("sttsCd"))
                && String.valueOf(m.get("failRsn")).startsWith("압축 해제 실패")));
    }
}
