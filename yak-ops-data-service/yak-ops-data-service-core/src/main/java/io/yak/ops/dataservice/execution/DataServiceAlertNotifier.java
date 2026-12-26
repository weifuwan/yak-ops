package io.yak.ops.dataservice.execution;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataServiceAlertEventPO;
import io.yak.ops.dao.entity.DataServiceAlertRulePO;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.repository.dataservice.DataServiceAlertEventDao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import javax.annotation.PreDestroy;

import lombok.RequiredArgsConstructor;

/** Sends alert webhooks asynchronously so alert delivery never blocks API invocation. */
@Component
@RequiredArgsConstructor
public class DataServiceAlertNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(DataServiceAlertNotifier.class);
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 3000;

    private final DataServiceAlertEventDao alertEventDao;
    private final ExecutorService executor = Executors.newFixedThreadPool(2, new ThreadFactory() {
        private final AtomicInteger counter = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "data-service-alert-webhook-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    });

    public void notify(DataServiceApiPO api, DataServiceAlertRulePO rule, DataServiceAlertEventPO event) {
        try {
            executor.execute(() -> send(api, rule, event));
        } catch (RejectedExecutionException exception) {
            alertEventDao.updateWebhookResult(event.getId(),
                    DataServiceAlertEventPO.WEBHOOK_FAILED, "告警通知队列已满");
        }
    }

    private void send(DataServiceApiPO api, DataServiceAlertRulePO rule, DataServiceAlertEventPO event) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(rule.getWebhookUrl());
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("User-Agent", "YakOps-DataService-Alert/1.0");
            byte[] payload = JSONUtils.toJsonString(payload(api, rule, event))
                    .getBytes(StandardCharsets.UTF_8);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }
            int status = connection.getResponseCode();
            if (status >= 200 && status < 300) {
                alertEventDao.updateWebhookResult(event.getId(), DataServiceAlertEventPO.WEBHOOK_SENT, null);
            } else {
                alertEventDao.updateWebhookResult(event.getId(), DataServiceAlertEventPO.WEBHOOK_FAILED,
                        limit("HTTP " + status, 500));
            }
        } catch (Exception exception) {
            LOG.warn("Data Service alert webhook failed: eventId={}, ruleId={}, cause={}",
                    event.getId(), rule.getId(), exception.getMessage());
            alertEventDao.updateWebhookResult(event.getId(), DataServiceAlertEventPO.WEBHOOK_FAILED,
                    limit(exception.getMessage() == null ? exception.getClass().getSimpleName()
                            : exception.getMessage(), 500));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private Map<String, Object> payload(DataServiceApiPO api, DataServiceAlertRulePO rule,
                                        DataServiceAlertEventPO event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", "data_service.alert");
        payload.put("eventId", event.getId());
        payload.put("projectCode", event.getProjectCode());
        payload.put("apiId", event.getApiId());
        payload.put("apiName", api == null ? null : api.getName());
        payload.put("apiPath", api == null ? null : api.getPath());
        payload.put("ruleId", event.getRuleId());
        payload.put("ruleName", event.getRuleName());
        payload.put("metric", event.getMetric());
        payload.put("threshold", event.getThresholdValue());
        payload.put("observed", event.getObservedValue());
        payload.put("sampleCount", event.getSampleCount());
        payload.put("windowMinutes", event.getWindowMinutes());
        payload.put("message", event.getMessage());
        payload.put("triggeredAt", event.getCreateTime() == null
                ? Instant.now().toString() : Instant.ofEpochMilli(event.getCreateTime().getTime()).toString());
        return payload;
    }

    private String limit(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
