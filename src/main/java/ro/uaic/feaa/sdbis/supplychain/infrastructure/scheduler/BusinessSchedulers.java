package ro.uaic.feaa.sdbis.supplychain.infrastructure.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.calitate.api.ICalitateModuleApi;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.IComenziModuleApi;
import ro.uaic.feaa.sdbis.supplychain.facturi.api.IFacturiModuleApi;
import ro.uaic.feaa.sdbis.supplychain.shared.DistributedLockService;
import ro.uaic.feaa.sdbis.supplychain.shared.InboxRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.OutboxRepo;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import ro.uaic.feaa.sdbis.supplychain.securitate.RevokedTokenRepository;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.fx.ExchangeRateService;

/**
 * Cele 4 Schedulere de Business conforme cu Tabelul 1.1 si Sectiunea 8 din Master Blueprint:
 * 1. ComandaConfirmareTimeout (48h)
 * 2. CalculCalificativLunar (Ultima zi a lunii)
 * 3. ExpirareCertificariInspectori (Zilnic la 08:00)
 * 4. VerificareScadenteFacturi (Zilnic la 08:30)
 * Plus maintenance and retention scheduler for Transactional Outbox / Inbox.
 *
 * Secured with database-level Distributed Locking for cluster scaling.
 */
@Component
public class BusinessSchedulers {

    private static final Logger log = LoggerFactory.getLogger(BusinessSchedulers.class);

    private final IComenziModuleApi comenziApi;
    private final ICalitateModuleApi calitateApi;
    private final IFacturiModuleApi facturiApi;
    private final OutboxRepo outboxRepo;
    private final InboxRepo inboxRepo;
    private final DistributedLockService distributedLockService;
    private final IJurnalAudit jurnalAudit;
    private final ObjectProvider<RevokedTokenRepository> revokedTokenRepositoryProvider;
    private final ObjectProvider<ExchangeRateService> exchangeRateServiceProvider;

    public BusinessSchedulers(IComenziModuleApi comenziApi,
                              ICalitateModuleApi calitateApi,
                              IFacturiModuleApi facturiApi,
                              OutboxRepo outboxRepo,
                              InboxRepo inboxRepo,
                              DistributedLockService distributedLockService) {
        this(comenziApi, calitateApi, facturiApi, outboxRepo, inboxRepo, distributedLockService, null, null, null);
    }

    public BusinessSchedulers(IComenziModuleApi comenziApi,
                              ICalitateModuleApi calitateApi,
                              IFacturiModuleApi facturiApi,
                              OutboxRepo outboxRepo,
                              InboxRepo inboxRepo,
                              DistributedLockService distributedLockService,
                              IJurnalAudit jurnalAudit) {
        this(comenziApi, calitateApi, facturiApi, outboxRepo, inboxRepo, distributedLockService, jurnalAudit, null, null);
    }

    @Autowired
    public BusinessSchedulers(IComenziModuleApi comenziApi,
                              ICalitateModuleApi calitateApi,
                              IFacturiModuleApi facturiApi,
                              OutboxRepo outboxRepo,
                              InboxRepo inboxRepo,
                              DistributedLockService distributedLockService,
                              @Autowired(required = false) IJurnalAudit jurnalAudit,
                              @Autowired(required = false) ObjectProvider<RevokedTokenRepository> revokedTokenRepositoryProvider,
                              @Autowired(required = false) ObjectProvider<ExchangeRateService> exchangeRateServiceProvider) {
        this.comenziApi = comenziApi;
        this.calitateApi = calitateApi;
        this.facturiApi = facturiApi;
        this.outboxRepo = outboxRepo;
        this.inboxRepo = inboxRepo;
        this.distributedLockService = distributedLockService;
        this.jurnalAudit = jurnalAudit;
        this.revokedTokenRepositoryProvider = revokedTokenRepositoryProvider;
        this.exchangeRateServiceProvider = exchangeRateServiceProvider;
    }

    @Scheduled(cron = "0 0 * * * *")
    public void verificaTimeoutConfirmareComenzi() {
        if (!distributedLockService.tryLock("verificaTimeoutConfirmareComenzi", Duration.ofMinutes(15))) {
            log.info("[Scheduler] Job 'verificaTimeoutConfirmareComenzi' deja rulat pe alt nod.");
            return;
        }
        try {
            comenziApi.proceseazaTimeoutConfirmareComenzi();
        } finally {
            distributedLockService.releaseLock("verificaTimeoutConfirmareComenzi");
        }
    }

    @Scheduled(cron = "0 0 23 L * *")
    public void calculScorecardLunarAutomat() {
        if (!distributedLockService.tryLock("calculScorecardLunarAutomat", Duration.ofHours(2))) {
            log.info("[Scheduler] Job 'calculScorecardLunarAutomat' deja rulat pe alt nod.");
            return;
        }
        try {
            calitateApi.proceseazaCalculScorecardLunarAutomat();
        } finally {
            distributedLockService.releaseLock("calculScorecardLunarAutomat");
        }
    }

    @Scheduled(cron = "0 0 8 * * *")
    public void verificaExpirareCertificari() {
        if (!distributedLockService.tryLock("verificaExpirareCertificari", Duration.ofHours(1))) {
            log.info("[Scheduler] Job 'verificaExpirareCertificari' deja rulat pe alt nod.");
            return;
        }
        try {
            calitateApi.proceseazaExpirareCertificariInspectori();
        } finally {
            distributedLockService.releaseLock("verificaExpirareCertificari");
        }
    }

    @Scheduled(cron = "0 30 8 * * *")
    public void verificaScadenteFacturi() {
        if (!distributedLockService.tryLock("verificaScadenteFacturi", Duration.ofHours(1))) {
            log.info("[Scheduler] Job 'verificaScadenteFacturi' deja rulat pe alt nod.");
            return;
        }
        try {
            facturiApi.proceseazaVerificareScadenteFacturi();
        } finally {
            distributedLockService.releaseLock("verificaScadenteFacturi");
        }
    }

    @Scheduled(cron = "0 0 2 * * *")
    @Transactional
    public void purjareEvenimenteProcesateOutboxSiInbox() {
        if (!distributedLockService.tryLock("purjareEvenimenteProcesateOutboxSiInbox", Duration.ofHours(1))) {
            log.info("[Scheduler] Job 'purjareEvenimenteProcesateOutboxSiInbox' already executed by another node.");
            return;
        }
        try {
            Instant now = Instant.now();
            Instant cutoff = now.minus(30, ChronoUnit.DAYS);
            int outboxPurged = outboxRepo.purgePublishedEventsOlderThan(cutoff);
            int inboxPurged = inboxRepo.purgeProcessedEventsOlderThan(cutoff);
            int revokedTokensPurged = 0;
            RevokedTokenRepository revokedTokenRepo = revokedTokenRepositoryProvider != null
                    ? revokedTokenRepositoryProvider.getIfAvailable()
                    : null;
            if (revokedTokenRepo != null) {
                revokedTokensPurged = revokedTokenRepo.deleteExpired(now);
            }
            log.info("[Retention Purge] Outbox: {}, Inbox: {} (>30d), Expired revoked JWTs: {}.",
                outboxPurged, inboxPurged, revokedTokensPurged);
        } finally {
            distributedLockService.releaseLock("purjareEvenimenteProcesateOutboxSiInbox");
        }
    }

    /**
     * Daily job at 03:00 to archive audit logs older than 90 days into cold storage (OPS-01).
     * Intentionally non-transactional at the outer loop so each 500-row batch commits independently
     * via JurnalAuditService.arhiveazaLoguriVechi without holding a long-running table lock.
     */
    @Scheduled(cron = "0 0 3 * * ?")
    public void archiveOldAuditLogs() {
        if (!distributedLockService.tryLock("archiveOldAuditLogs", Duration.ofHours(1))) {
            log.info("[Scheduler] Job 'archiveOldAuditLogs' deja rulat pe alt nod.");
            return;
        }
        try {
            if (jurnalAudit == null) {
                return;
            }
            Instant cutoff = Instant.now().minus(90, ChronoUnit.DAYS);
            int totalArchived = 0;
            int batch;
            do {
                batch = jurnalAudit.arhiveazaLoguriVechi(cutoff, 500);
                totalArchived += batch;
            } while (batch == 500);
            log.info("[Retention Audit Archival] Successfully archived {} aged audit records (>90 days) into cold storage.", totalArchived);
        } finally {
            distributedLockService.releaseLock("archiveOldAuditLogs");
        }
    }

    /**
     * Weekday job at 13:05 Europe/Bucharest (immediately after BNR publishes official daily rates at 13:00).
     * Synchronizes live BNR/ECB FX rates and persists them into fx_rates for historical valuation.
     */
    @Scheduled(cron = "0 5 13 * * MON-FRI", zone = "Europe/Bucharest")
    public void syncDailyBnrFxRates() {
        if (!distributedLockService.tryLock("syncDailyBnrFxRates", Duration.ofMinutes(30))) {
            log.info("[Scheduler] Job 'syncDailyBnrFxRates' already executed by another node.");
            return;
        }
        try {
            ExchangeRateService fxService = exchangeRateServiceProvider != null
                    ? exchangeRateServiceProvider.getIfAvailable()
                    : null;
            if (fxService == null) {
                return;
            }
            ExchangeRateService.FxSnapshot snapshot = fxService.forceRefresh("RON");
            log.info("[Scheduler] Daily FX sync complete: source={}, asOfDate={}, live={}, currencies={}",
                    snapshot.source(), snapshot.asOfDate(), snapshot.live(), snapshot.supportedCurrencies().size());
        } finally {
            distributedLockService.releaseLock("syncDailyBnrFxRates");
        }
    }
}
