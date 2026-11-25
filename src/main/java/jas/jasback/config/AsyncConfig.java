package jas.jasback.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 표준봇 비동기 처리(@Async("chatBotExecutor")) · 시큐어코딩 점검(@Async("secureScanExecutor")) · 승인 대기 리마인드 스케줄(@Scheduled)
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    @Bean(name = "chatBotExecutor")
    public ThreadPoolTaskExecutor chatBotExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        // AI 추천(최대 10초)이 몰려도 서버가 버티도록 동시 처리 수 제한
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("chat-bot-");
        executor.initialize();
        return executor;
    }

    /** 시큐어코딩 점검 (@Async("secureScanExecutor")) : 큰 ZIP 점검이 다른 요청을 막지 않도록 2개씩, 나머지는 대기 */
    @Bean(name = "secureScanExecutor")
    public ThreadPoolTaskExecutor secureScanExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("secure-scan-");
        executor.initialize();
        return executor;
    }
}
