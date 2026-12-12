package com.fandianer.job;

import com.fandianer.app.service.CookService;
import com.fandianer.app.service.DailySummaryService;
import com.fandianer.domain.entity.Family;
import com.fandianer.domain.mapper.FamilyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 两条兜底任务。
 * 都不做业务判断，只负责「把漏掉的东西补上」。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CookMaintenanceJob {

    private final CookService cookService;
    private final DailySummaryService dailySummaryService;
    private final FamilyMapper familyMapper;

    /**
     * 超时会话收尾。每 10 分钟一次。
     * 没有这一步，用户忘了点完成就会留下一个 3000 分钟的会话，所有均值全毁。
     */
    @Scheduled(initialDelay = 60_000, fixedDelay = 600_000)
    public void sweepTimeoutSessions() {
        try {
            int n = cookService.sweepTimeout();
            if (n > 0) {
                log.info("超时会话收尾: {} 条", n);
            }
        } catch (Exception e) {
            // 定时任务的异常必须吃掉，否则调度线程会停
            log.error("超时会话收尾失败", e);
        }
    }

    /** 每天 01:00 重算昨天与今天的日聚合，防止某次完成回调没跑成 */
    @Scheduled(cron = "0 0 1 * * ?")
    public void recalcDailySummary() {
        List<Family> families = familyMapper.selectList(null);
        LocalDate yesterday = LocalDate.now().minusDays(1);
        for (Family f : families) {
            try {
                dailySummaryService.recalcDay(f.getId(), yesterday);
                dailySummaryService.recalcDay(f.getId(), LocalDate.now());
            } catch (Exception e) {
                log.error("日聚合重算失败: familyId={}", f.getId(), e);
            }
        }
    }
}
