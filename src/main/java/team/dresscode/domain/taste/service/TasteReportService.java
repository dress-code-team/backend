package team.dresscode.domain.taste.service;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import team.dresscode.common.response.ApiException;
import team.dresscode.domain.taste.repository.TasteReportRepository;
import team.dresscode.domain.taste.repository.TasteReportRepository.Input;
import team.dresscode.domain.taste.repository.TasteReportRepository.ReportRow;
import tools.jackson.databind.ObjectMapper;

@Service
public class TasteReportService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(TasteReportService.class);
    private final TasteReportRepository reports;
    private final TasteAnalyzer analyzer;
    private final TransactionTemplate transaction;
    private final Executor executor;
    private final ObjectMapper json;

    public TasteReportService(TasteReportRepository reports, TasteAnalyzer analyzer, TransactionTemplate transaction,
            @Qualifier("tasteReportExecutor") Executor executor, ObjectMapper json) {
        this.reports = reports;
        this.analyzer = analyzer;
        this.transaction = transaction;
        this.executor = executor;
        this.json = json;
    }

    @Bean
    static ThreadPoolTaskExecutor tasteReportExecutor() {
        var pool = new ThreadPoolTaskExecutor();
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(2);
        pool.setQueueCapacity(20);
        pool.setThreadNamePrefix("taste-report-");
        return pool;
    }

    @Override
    public void run(ApplicationArguments args) {
        // 팀의 단일 API 인스턴스 운영 기준. 재시작하면 메모리에 있던 평가 원문은 복구할 수 없다.
        reports.interruptUnfinished();
    }

    private record Job(long id, Input input) {}

    public enum ReportStatus { PENDING, RUNNING, SUCCEEDED, FAILED }

    public record ReportView(long reportId, ReportStatus status, int recordCount, TasteAnalyzer.Result result) {}

    public ReportView latest(long owner) {
        return reports.latestSuccess(owner).map(this::toView).orElse(null);
    }

    public ReportView get(long owner, long id) {
        return reports.findOwned(owner, id).map(this::toView)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TASTE404", "리포트를 찾을 수 없습니다."));
    }

    private ReportView toView(ReportRow row) {
        var status = ReportStatus.valueOf(row.status());
        var result = status == ReportStatus.SUCCEEDED
                ? json.readValue(row.resultJson(), TasteAnalyzer.Result.class) : null;
        return new ReportView(row.id(), status, row.count(), result);
    }

    public long request(long owner) {
        Job job = transaction.execute(status -> {
            if (!reports.lockUser(owner)) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH401", "로그인이 필요합니다.");
            }
            if (reports.active(owner)) {
                throw new ApiException(HttpStatus.CONFLICT, "TASTE409", "이미 리포트를 만들고 있습니다.");
            }
            var input = reports.snapshot(owner);
            if (input.fittings().isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "TASTE4002", "피팅 기록을 한 벌 이상 남겨 주세요.");
            }
            return new Job(reports.insert(owner, input.fittings().size()), input);
        });

        // 접수가 커밋되고 회원 잠금이 풀린 뒤에만 분석을 시작한다.
        try {
            executor.execute(() -> analyze(job));
        } catch (RejectedExecutionException full) {
            reports.fail(job.id());
        }
        return job.id();
    }

    private void analyze(Job job) {
        try {
            if (!reports.start(job.id())) {
                return;
            }
            var result = analyzer.analyze(job.input());
            result.validate(job.input());
            reports.succeed(job.id(), json.writeValueAsString(result));
        } catch (RuntimeException failure) {
            // API 응답 본문이나 평가 원문이 로그에 남지 않도록 예외 종류만 기록한다.
            log.warn("취향 리포트 생성 실패 reportId={} cause={}", job.id(), failure.getClass().getSimpleName());
            reports.fail(job.id());
        }
    }
}
