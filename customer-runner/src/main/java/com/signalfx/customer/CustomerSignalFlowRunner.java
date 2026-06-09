package com.signalfx.customer;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.signalfx.signalflow.client.ChannelMessage;
import com.signalfx.signalflow.client.ChannelMessage.DataMessage;
import com.signalfx.signalflow.client.ChannelMessage.JobProgressMessage;
import com.signalfx.signalflow.client.ChannelMessage.JobStartMessage;
import com.signalfx.signalflow.client.ChannelMessage.MetadataMessage;
import com.signalfx.signalflow.client.Computation;
import com.signalfx.signalflow.client.ServerSentEventsTransport;
import com.signalfx.signalflow.client.SignalFlowClient;
import com.signalfx.signalflow.client.SignalFlowTransport;

/**
 * Executes a customer SignalFlow program via the HTTP execute API and prints
 * results in a human-readable, host-grouped report.
 *
 * <p>Configuration is loaded from an external properties file containing
 * {@code realm}, {@code X-SF-TOKEN}, and {@code data} (the SignalFlow program).
 * The runner calls {@code https://{realm}.signalfx.com/v2/signalflow/execute}.
 */
public class CustomerSignalFlowRunner {

    private static final Logger log = LoggerFactory.getLogger(CustomerSignalFlowRunner.class);
    private static final String DEFAULT_CONFIG_FILE = "signalflow.properties";
    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);
    private static final DecimalFormat VALUE_FORMAT = new DecimalFormat("#,##0.##");

    private static final Map<String, String> PUBLISH_LABEL_NAMES;

    static {
        Map<String, String> labels = new HashMap<String, String>();
        labels.put("D", "Disk Used (%)");
        labels.put("G", "Memory Used (%)");
        labels.put("J", "CPU Utilization (%)");
        PUBLISH_LABEL_NAMES = Collections.unmodifiableMap(labels);
    }

    public static void main(String[] args) throws Exception {
        Path configPath = resolveConfigPath(args);
        Properties config = loadConfig(configPath);

        String token = require(config, "X-SF-TOKEN");
        String realm = require(config, "realm");
        String program = require(config, "data");

        long now = System.currentTimeMillis();
        Long start = readOptionalLong(config, "query.start.ms", now - 300_000L);
        Long stop = readOptionalLong(config, "query.stop.ms", now);
        Boolean immediate = readOptionalBoolean(config, "query.immediate", true);

        String apiHost = realm + ".signalfx.com";
        log.info("Executing SignalFlow program against https://{}/v2/signalflow/execute", apiHost);

        SignalFlowTransport transport = new ServerSentEventsTransport.TransportBuilder(token)
                .setHost(apiHost)
                .setAPIVersion(2)
                .build();

        ResultCollector collector = new ResultCollector();

        try (SignalFlowClient client = new SignalFlowClient(transport)) {
            Computation computation = client.execute(program, start, stop, null, null, null, immediate, null);
            processComputation(computation, collector);
            printReport(realm, apiHost, computation.getId(), collector);
        }
    }

    private static Path resolveConfigPath(String[] args) {
        if (args.length > 0) {
            return Paths.get(args[0]);
        }
        return Paths.get(DEFAULT_CONFIG_FILE);
    }

    private static Properties loadConfig(Path configPath) throws IOException {
        if (!Files.isRegularFile(configPath)) {
            throw new IOException("Configuration file not found: " + configPath.toAbsolutePath());
        }

        Properties properties = new Properties();
        try (InputStream input = new FileInputStream(configPath.toFile())) {
            properties.load(input);
        }
        return properties;
    }

    private static String require(Properties config, String key) {
        String value = config.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required configuration property: " + key);
        }
        return value.trim();
    }

    private static Long readOptionalLong(Properties config, String key, long defaultValue) {
        String value = config.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        return Long.parseLong(value.trim());
    }

    private static Boolean readOptionalBoolean(Properties config, String key, boolean defaultValue) {
        String value = config.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        return Boolean.parseBoolean(value.trim());
    }

    private static void processComputation(Computation computation, ResultCollector collector) {
        for (ChannelMessage message : computation) {
            switch (message.getType()) {
            case JOB_START:
                log.info("Computation started with handle {}", ((JobStartMessage) message).getHandle());
                break;

            case JOB_PROGRESS:
                log.debug("Computation progress: {}%", ((JobProgressMessage) message).getProgress());
                break;

            case METADATA_MESSAGE:
                MetadataMessage metadataMessage = (MetadataMessage) message;
                collector.recordMetadata(metadataMessage.getTsId(), metadataMessage.getProperties());
                break;

            case DATA_MESSAGE:
                DataMessage dataMessage = (DataMessage) message;
                collector.recordData(dataMessage.getLogicalTimestampMs(), dataMessage.getData(), computation);
                break;

            default:
                break;
            }
        }
    }

    private static void printReport(String realm, String apiHost, String computationId,
                                    ResultCollector collector) {
        System.out.println();
        System.out.println("================================================================");
        System.out.println(" SignalFlow Results");
        System.out.println("================================================================");
        System.out.printf("Realm:          %s%n", realm);
        System.out.printf("API endpoint:   https://%s/v2/signalflow/execute%n", apiHost);
        if (computationId != null) {
            System.out.printf("Computation ID: %s%n", computationId);
        }
        if (collector.latestTimestampMs >= 0) {
            System.out.printf("Data timestamp: %s UTC%n",
                    TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(collector.latestTimestampMs)));
        } else {
            System.out.println("Data timestamp: (no data received)");
        }
        System.out.println();

        if (collector.hostMetrics.isEmpty()) {
            System.out.println("No metric values were returned for the configured query window.");
            return;
        }

        for (Map.Entry<String, Map<String, Double>> hostEntry : collector.hostMetrics.entrySet()) {
            System.out.printf("Host: %s%n", hostEntry.getKey());
            for (Map.Entry<String, Double> metricEntry : hostEntry.getValue().entrySet()) {
                System.out.printf("  %-22s %s%n",
                        metricEntry.getKey() + ":",
                        VALUE_FORMAT.format(metricEntry.getValue()));
            }
            System.out.println();
        }
    }

    private static final class ResultCollector {

        private final Map<String, Map<String, Object>> metadataByTsId = new HashMap<String, Map<String, Object>>();
        private final Map<String, Map<String, Double>> hostMetrics = new TreeMap<String, Map<String, Double>>();
        private long latestTimestampMs = -1L;

        private void recordMetadata(String tsId, Map<String, Object> properties) {
            metadataByTsId.put(tsId, properties);
        }

        private void recordData(long logicalTimestampMs, Map<String, Number> data, Computation computation) {
            latestTimestampMs = Math.max(latestTimestampMs, logicalTimestampMs);

            for (Map.Entry<String, Number> entry : data.entrySet()) {
                String tsId = entry.getKey();
                Map<String, Object> metadata = metadataByTsId.get(tsId);
                if (metadata == null) {
                    metadata = computation.getMetadata(tsId);
                }
                if (metadata == null) {
                    continue;
                }

                String hostName = stringProperty(metadata, "host.name", "unknown-host");
                String publishLabel = resolvePublishLabel(metadata);
                String metricName = PUBLISH_LABEL_NAMES.containsKey(publishLabel)
                        ? PUBLISH_LABEL_NAMES.get(publishLabel)
                        : publishLabel;

                Map<String, Double> metricsForHost = hostMetrics.get(hostName);
                if (metricsForHost == null) {
                    metricsForHost = new LinkedHashMap<String, Double>();
                    hostMetrics.put(hostName, metricsForHost);
                }
                metricsForHost.put(metricName, entry.getValue().doubleValue());
            }
        }

        private static String resolvePublishLabel(Map<String, Object> metadata) {
            String streamLabel = stringProperty(metadata, "sf_streamLabel", null);
            if (streamLabel != null && !streamLabel.isEmpty()) {
                return streamLabel;
            }

            String metricName = stringProperty(metadata, "sf_metric", "metric");
            if (metricName.contains(".")) {
                return metricName.substring(metricName.lastIndexOf('.') + 1);
            }
            return metricName;
        }

        private static String stringProperty(Map<String, Object> metadata, String key, String defaultValue) {
            Object value = metadata.get(key);
            if (value == null) {
                return defaultValue;
            }
            String text = value.toString().trim();
            return text.isEmpty() ? defaultValue : text;
        }
    }
}
