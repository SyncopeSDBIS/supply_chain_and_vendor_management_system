package ro.uaic.feaa.sdbis.supplychain.infrastructure.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Enterprise Configuration for Decoupled Asynchronous Processing.
 * Elimină riscul de blocare / deadlock în HikariCP Connection Pool
 * prin izolarea operațiunilor de audit și propagării evenimentelor de domeniu pe thread-pool-uri dedicate.
 */
@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

    private static final Logger log = LoggerFactory.getLogger(AsyncConfig.class);

    /**
     * Thread Pool dedicat exclusiv jurnalizării de securitate și audit (JurnalAuditService).
     * Previne epuizarea conexiunilor JDBC prin execuția append-only în afara tranzacției web/business.
     */
    @Bean(name = "auditTaskExecutor")
    public ThreadPoolTaskExecutor auditTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(2000);
        executor.setThreadNamePrefix("AuditExec-");
        executor.setDaemon(true);
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        log.info("[AsyncConfig] Initialized auditTaskExecutor: core=4, max=10, queue=2000, daemon=true");
        return executor;
    }

    /**
     * Thread Pool dedicat propagării decuplate a evenimentelor de domeniu cross-module (TransactionalEventListeners).
     */
    @Bean(name = "domainEventsTaskExecutor")
    public ThreadPoolTaskExecutor domainEventsTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix("DomainEvt-");
        executor.setDaemon(true);
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        log.info("[AsyncConfig] Initialized domainEventsTaskExecutor: core=4, max=16, queue=1000, daemon=true");
        return executor;
    }

    @Override
    public Executor getAsyncExecutor() {
        return domainEventsTaskExecutor();
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (throwable, method, params) -> {
            log.error("[Async Exception] Error during async execution in method: {} - Message: {}",
                    method.getName(), throwable.getMessage(), throwable);
        };
    }
}
