package pe.edu.utp.icastay.ai.history;

import java.util.concurrent.TimeUnit;
import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class AiHistoryConfiguration {
    @Bean
    org.springframework.boot.ApplicationRunner aiHistoryTargetDiagnostic(
            org.springframework.data.mongodb.core.MongoTemplate mongo) {
        // Local metadata only: no ping, collection read, index creation or credential logging.
        return args -> org.slf4j.LoggerFactory.getLogger(AiHistoryConfiguration.class).info(
                "AI_HISTORY_TARGET databaseExpected={} collectionExpected={}",
                "icastay_ai".equals(mongo.getDb().getName()),
                AiConversationDocument.COLLECTION.equals(mongo.getCollectionName(AiConversationDocument.class)));
    }

    @Bean
    MongoClientSettingsBuilderCustomizer aiHistoryMongoLimits() {
        return builder -> builder.timeout(3, TimeUnit.SECONDS).retryReads(false).retryWrites(false)
                .applyToClusterSettings(cluster -> cluster.serverSelectionTimeout(2, TimeUnit.SECONDS))
                .applyToSocketSettings(socket -> socket.connectTimeout(2, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS))
                .applyToConnectionPoolSettings(pool -> pool.maxSize(5).maxWaitTime(2, TimeUnit.SECONDS));
    }
}
