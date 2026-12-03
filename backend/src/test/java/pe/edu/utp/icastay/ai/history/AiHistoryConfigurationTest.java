package pe.edu.utp.icastay.ai.history;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.mongodb.client.MongoDatabase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.mongodb.core.MongoTemplate;

@ExtendWith(OutputCaptureExtension.class)
class AiHistoryConfigurationTest {
    @Test void reportsOnlyTargetMatchWithoutNetworkOrNames(CapturedOutput output) throws Exception {
        var mongo = mock(MongoTemplate.class);
        var database = mock(MongoDatabase.class);
        when(mongo.getDb()).thenReturn(database);
        when(database.getName()).thenReturn("icastay_ai", "private-database-marker");
        when(mongo.getCollectionName(AiConversationDocument.class)).thenReturn("ai_conversations");
        var diagnostic = new AiHistoryConfiguration().aiHistoryTargetDiagnostic(mongo);
        diagnostic.run(new DefaultApplicationArguments());
        diagnostic.run(new DefaultApplicationArguments());
        assertTrue(output.getOut().contains("databaseExpected=true collectionExpected=true"));
        assertTrue(output.getOut().contains("databaseExpected=false collectionExpected=true"));
        assertFalse(output.getAll().contains("private-database-marker"));
        verify(mongo, times(2)).getDb();
        verify(mongo, times(2)).getCollectionName(AiConversationDocument.class);
        verify(database, times(2)).getName();
        verifyNoMoreInteractions(mongo, database);
    }
}
