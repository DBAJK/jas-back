package jas.jasback.domain.secure.service;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.secure.dao.SecureDao;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * 시큐어코딩 1차 line rule 점검 (비동기, @Async("secureScanExecutor"))
 *   ZIP 을 디스크에 풀지 않고 항목을 하나씩 읽어 한 줄씩 사용 중인 룰(정규식)을 적용한다
 *   - 고른 확장자만, 파일 하나 5MB · 전체 500MB · 항목 5만 개 까지 (압축 폭탄 방지)
 *   - 한 줄은 앞 2,000자만 검사 (정규식 폭주 방지)
 *   - 같은 프로젝트에서 오탐으로 등록한 (룰 · 파일 · 줄 내용) 은 자동으로 오탐 처리
 *   - 탐지는 점검당 최대 10만 건까지 저장
 *   - 파일명 인코딩은 UTF-8 → 안 되면 MS949 (윈도우 압축) 로 다시 연다
 *   - 실패하면 실패 단계(FAIL_STEP)와 사유(FAIL_RSN)를 남긴다 (jas-back sql/07_sec_fail_step.sql)
 *       READY 점검 준비 → RULE 룰 불러오기 → UNZIP 압축 해제 → SCAN 룰 점검 → SAVE 결과 저장
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SecureScanWorker {
    private static final long MAX_ENTRY_BYTES = 5L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 500L * 1024 * 1024;
    private static final int MAX_ENTRIES = 50_000;
    private static final int MAX_FINDINGS = 100_000;
    private static final int MAX_LINE_SCAN = 2_000;
    private static final int MAX_LINE_SAVE = 500;
    private static final int BATCH_SIZE = 500;
    private static final Pattern SECRET_VALUE = Pattern.compile("([:=]\\s*[\"']?)([^\\s\"',;)]+)");

    private final SecureDao secureDao;

    /** 이 시간(분)이 지나도록 끝나지 않은 점검은 멈춘 것으로 본다 (점검은 보통 몇 분 안에 끝난다) */
    @Value("${jas.secure.stale-minutes:60}")
    private int staleMinutes;

    /**
     * 멈춘 점검 정리 : 서버가 점검 도중 내려가면 그 점검은 '대기 · 점검 중'으로 남아 그 사용자의 다음 점검을 막는다.
     * 같은 DB 를 쓰는 서버(배포 컨테이너 · 개발 PC · Jenkins 테스트)가 여럿이라, 서버가 뜰 때 진행 중인 점검을 모두 실패로 바꾸면
     * 다른 서버에서 돌고 있는 점검까지 끊긴다. 그래서 오래된(staleMinutes 초과) 점검만 주기적으로 정리한다.
     */
    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT10M")
    public void failUnfinished() {
        try {
            int cnt = secureDao.failUnfinishedScans(new BaseMap().set("staleMinutes", staleMinutes));
            if (cnt > 0) log.info("[secure] {}분 넘게 끝나지 않은 점검 {}건을 실패로 정리했습니다.", staleMinutes, cnt);
        } catch (Exception e) {
            // 03_secure.sql 을 아직 적용하지 않은 DB 에서도 서버는 떠야 한다
            log.warn("[secure] 중단된 점검 정리 실패 : {}", e.getMessage());
        }
    }

    @Async("secureScanExecutor")
    public void run(long scanSn, Integer projectId, Path zipPath, Set<String> exts) {
        BaseMap key = new BaseMap().set("scanSn", scanSn);
        Step step = new Step();
        try {
            secureDao.updateScanStatus(new BaseMap().set("scanSn", scanSn).set("sttsCd", "RUNNING"));
            Set<String> fpKeys = new HashSet<>(secureDao.getFpKeyList(new BaseMap().set("projectId", projectId)));

            step.cur = "RULE";
            List<Rule> rules = loadRules(exts);

            int fileCnt = scanZip(scanSn, zipPath, exts, rules, fpKeys, step);

            step.cur = "SAVE";
            secureDao.updateScanCount(key);
            secureDao.updateScanStatus(new BaseMap().set("scanSn", scanSn).set("sttsCd", "DONE").set("fileCnt", fileCnt));
        } catch (ZipException e) {
            fail(scanSn, "UNZIP", "압축 해제 실패 : ZIP 파일이 아니거나 손상되었습니다. (" + message(e) + ")");
        } catch (ScanLimitException e) {
            fail(scanSn, step.cur, e.getMessage());
        } catch (IllegalArgumentException e) {
            // 압축 해제 중이면 파일 이름을 못 읽은 것, 아니면 점검 로직 오류 (예: 경로 처리)
            if ("UNZIP".equals(step.cur)) {
                fail(scanSn, "UNZIP", "압축 해제 실패 : ZIP 안 파일 이름을 읽을 수 없습니다. (" + message(e) + ")");
            } else {
                log.error("[secure] 점검 실패 {} ({})", scanSn, step.cur, e);
                fail(scanSn, step.cur, message(e));
            }
        } catch (Exception e) {
            log.error("[secure] 점검 실패 {} ({})", scanSn, step.cur, e);
            fail(scanSn, step.cur, message(e));
        } finally {
            try {
                Files.deleteIfExists(zipPath);
            } catch (IOException e) {
                log.warn("[secure] 임시 파일 삭제 실패 {}", zipPath);
            }
        }
    }

    private void fail(long scanSn, String step, String reason) {
        try {
            secureDao.updateScanCount(new BaseMap().set("scanSn", scanSn));
            secureDao.updateScanStatus(new BaseMap().set("scanSn", scanSn).set("sttsCd", "FAIL").set("failStep", step)
                    .set("failRsn", reason.length() > 1000 ? reason.substring(0, 1000) : reason));
        } catch (Exception e) {
            log.error("[secure] 실패 상태 저장 실패 {}", scanSn, e);
        }
    }

    private List<Rule> loadRules(Set<String> exts) {
        List<Rule> rules = new ArrayList<>();
        for (BaseMap row : secureDao.getRuleList(new BaseMap().set("useYn", "Y"))) {
            Set<String> ruleExts = new HashSet<>();
            for (String ext : str(row.get("fileExts")).toLowerCase().split(",")) {
                if (!ext.isBlank() && exts.contains(ext.trim())) ruleExts.add(ext.trim());
            }
            if (ruleExts.isEmpty()) continue;
            try {
                rules.add(new Rule(str(row.get("ruleId")), str(row.get("actionSe")), "Y".equals(row.get("maskYn")),
                        Pattern.compile(str(row.get("pattern"))), ruleExts));
            } catch (PatternSyntaxException e) {
                log.warn("[secure] 룰 {} 정규식 오류로 건너뜀 : {}", row.get("ruleId"), e.getMessage());
            }
        }
        return rules;
    }

    /** 예외 메시지가 없으면 예외 이름 */
    private static String message(Exception e) {
        return e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
    }

    private int scanZip(long scanSn, Path zipPath, Set<String> exts, List<Rule> rules, Set<String> fpKeys, Step step) throws IOException {
        step.cur = "UNZIP";
        ZipFile zip = openZip(zipPath);
        try (zip) {
            ScanState state = new ScanState(scanSn, step);
            int entryCnt = 0;
            long totalBytes = 0;

            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                step.cur = "UNZIP";
                ZipEntry entry = entries.nextElement();
                if (++entryCnt > MAX_ENTRIES) {
                    throw new ScanLimitException("ZIP 안 파일이 " + MAX_ENTRIES + "개를 넘어 점검을 중단했습니다.");
                }
                if (entry.isDirectory()) continue;
                String path = entry.getName().replace('\\', '/');
                String ext = extension(path);
                if (!exts.contains(ext) || path.contains("__MACOSX/")) continue;
                if (entry.getSize() > MAX_ENTRY_BYTES) continue;

                step.cur = "SCAN";
                List<Rule> fileRules = rules.stream().filter(r -> r.exts.contains(ext)).toList();
                long read = scanEntry(zip, entry, path, fileRules, fpKeys, state);
                totalBytes += read;
                if (totalBytes > MAX_TOTAL_BYTES) {
                    throw new ScanLimitException("압축을 푼 소스가 500MB 를 넘어 점검을 중단했습니다.");
                }
                state.fileCnt++;
            }
            step.cur = "SCAN";
            state.flush();
            return state.fileCnt;
        }
    }

    /** UTF-8 로 파일명을 못 읽으면(윈도우에서 만든 한글 파일명 ZIP) MS949 로 다시 연다 */
    private ZipFile openZip(Path zipPath) throws IOException {
        // JDK 17 은 파일명을 못 읽으면 열 때 ZipException(bad entry name), 항목을 읽을 때 IllegalArgumentException 을 낸다
        try (ZipFile probe = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> entries = probe.entries();
            while (entries.hasMoreElements()) entries.nextElement();
        } catch (ZipException | IllegalArgumentException utf8Error) {
            try {
                return new ZipFile(zipPath.toFile(), Charset.forName("MS949"));
            } catch (ZipException ms949Error) {
                throw utf8Error instanceof ZipException ze ? ze : ms949Error;
            }
        }
        return new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8);
    }

    private long scanEntry(ZipFile zip, ZipEntry entry, String path, List<Rule> rules,
                           Set<String> fpKeys, ScanState state) throws IOException {
        long read = 0;
        try (InputStream in = new LimitedInputStream(zip.getInputStream(entry), MAX_ENTRY_BYTES);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                read += line.length() + 1;
                if (rules.isEmpty() || line.isBlank()) continue;
                String target = line.length() > MAX_LINE_SCAN ? line.substring(0, MAX_LINE_SCAN) : line;
                for (Rule rule : rules) {
                    Matcher matcher = rule.pattern.matcher(target);
                    if (!matcher.find()) continue;
                    String trimmed = target.strip();
                    String hash = sha256(trimmed);
                    String saved = rule.mask ? mask(trimmed) : trimmed;
                    state.add(new BaseMap()
                            .set("scanSn", state.scanSn)
                            .set("ruleId", rule.id)
                            .set("actionSe", rule.actionSe)
                            .set("filePath", path.length() > 500 ? path.substring(path.length() - 500) : path)
                            .set("lineNo", lineNo)
                            .set("lineCn", saved.length() > MAX_LINE_SAVE ? saved.substring(0, MAX_LINE_SAVE) : saved)
                            .set("lineHash", hash)
                            .set("fpYn", fpKeys.contains(rule.id + "|" + path + "|" + hash) ? "Y" : "N"));
                }
            }
        }
        return read;
    }

    /** 비밀값 가리기 : 'password = abc123' → 'password = ab****' */
    static String mask(String line) {
        Matcher matcher = SECRET_VALUE.matcher(line);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String value = matcher.group(2);
            String masked = value.length() <= 2 ? "****" : value.substring(0, 2) + "****";
            matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(1) + masked));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    static String extension(String path) {
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        return dot > slash ? path.substring(dot + 1).toLowerCase() : "";
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    /** 지금 진행 중인 단계 (실패하면 이 값이 실패 단계가 된다) */
    private static final class Step {
        String cur = "READY";
    }

    private record Rule(String id, String actionSe, boolean mask, Pattern pattern, Set<String> exts) {
    }

    /** 탐지를 모아 500건씩 저장 */
    private class ScanState {
        final long scanSn;
        final Step step;
        final List<BaseMap> buffer = new ArrayList<>();
        int findingSn = 0;
        int fileCnt = 0;

        ScanState(long scanSn, Step step) {
            this.scanSn = scanSn;
            this.step = step;
        }

        void add(BaseMap finding) {
            if (findingSn >= MAX_FINDINGS) return;
            buffer.add(finding.set("findingSn", ++findingSn));
            if (buffer.size() >= BATCH_SIZE) flush();
        }

        void flush() {
            if (buffer.isEmpty()) return;
            String prev = step.cur;
            step.cur = "SAVE";
            secureDao.insertFindingList(new ArrayList<>(buffer));
            buffer.clear();
            step.cur = prev;
        }
    }

    private static class ScanLimitException extends RuntimeException {
        ScanLimitException(String message) {
            super(message);
        }
    }

    /** 압축 항목이 적힌 크기보다 실제로 더 크게 풀리는 경우(압축 폭탄)를 막는다 */
    private static class LimitedInputStream extends FilterInputStream {
        private long remaining;

        LimitedInputStream(InputStream in, long limit) {
            super(in);
            this.remaining = limit;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) return -1;
            int b = super.read();
            if (b >= 0) remaining--;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) return -1;
            int n = super.read(b, off, (int) Math.min(len, remaining));
            if (n > 0) remaining -= n;
            return n;
        }
    }
}
