package com.xule.text2sql.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataRetrievalFailureException;

import com.xule.text2sql.config.Text2SqlProperties;
import com.xule.text2sql.conversation.ConversationStore;
import com.xule.text2sql.guard.SqlGuard;
import com.xule.text2sql.llm.GenerationResult;
import com.xule.text2sql.llm.SqlGenerator;
import com.xule.text2sql.prompt.PromptBuilder;
import com.xule.text2sql.query.QueryResult;
import com.xule.text2sql.query.QueryService;
import com.xule.text2sql.schema.SchemaService;

@ExtendWith(MockitoExtension.class)
class AskServiceTest {

    @Mock
    private SchemaService schemaService;

    @Mock
    private SqlGenerator sqlGenerator;

    @Mock
    private QueryService queryService;

    private ConversationStore conversationStore;
    private AskService askService;

    @BeforeEach
    void setUp() {
        Text2SqlProperties properties = new Text2SqlProperties();
        properties.setAllowedSchema("analytics_demo");
        properties.setAllowedTables(List.of("customers", "products", "orders", "order_items"));
        properties.setMaxRows(200);
        properties.setMaxSqlLength(4000);

        conversationStore = new ConversationStore();
        askService = new AskService(schemaService, new PromptBuilder(), sqlGenerator,
                new SqlGuard(properties), queryService, conversationStore);
        when(schemaService.describeSchema()).thenReturn("orders(id BIGINT PK, status VARCHAR(16))");
    }

    @Test
    void retriesAfterDatabaseErrorAndStoresSuccessfulTurn() {
        when(sqlGenerator.generateSql(anyString(), anyString()))
                .thenReturn(gen("SELECT bad_column FROM orders"))
                .thenReturn(gen("SELECT COUNT(*) AS cnt FROM orders"));
        when(queryService.execute(anyString()))
                .thenThrow(new DataRetrievalFailureException("Unknown column 'bad_column' in 'field list'"))
                .thenReturn(new QueryResult(List.of("cnt"), List.of(Map.of("cnt", 5)), false));

        AskResponse response = askService.ask(new AskRequest("有效订单数是多少？", "conv-retry"));

        assertThat(response.status()).isEqualTo("OK");
        assertThat(response.conversationId()).isEqualTo("conv-retry");
        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0)).containsEntry("cnt", 5);
        verify(sqlGenerator, times(2)).generateSql(anyString(), anyString());
        verify(sqlGenerator, times(1)).generateSql(anyString(), contains("Unknown column 'bad_column'"));
        assertThat(conversationStore.recent("conv-retry")).hasSize(1);
        assertThat(conversationStore.recent("conv-retry").get(0).sql()).isEqualTo("SELECT COUNT(*) AS cnt FROM orders");
    }

    @Test
    void stopsAfterThreeFailedAttempts() {
        when(sqlGenerator.generateSql(anyString(), anyString()))
                .thenReturn(gen("SELECT bad_column FROM orders"));
        when(queryService.execute(anyString()))
                .thenThrow(new DataRetrievalFailureException("Unknown column 'bad_column' in 'field list'"));

        AskResponse response = askService.ask(new AskRequest("有效订单数是多少？", null));

        assertThat(response.status()).isEqualTo("ERROR");
        assertThat(response.errorCode()).isEqualTo("QUERY_FAILED");
        verify(sqlGenerator, times(3)).generateSql(anyString(), anyString());
        assertThat(response.conversationId()).isNotBlank();
        assertThat(conversationStore.recent(response.conversationId())).isEmpty();
    }

    @Test
    void unsafeSqlIsBlockedBeforeQueryServiceAndNotRetried() {
        when(sqlGenerator.generateSql(anyString(), anyString()))
                .thenReturn(gen("DELETE FROM orders"));

        AskResponse response = askService.ask(new AskRequest("把订单删掉", "conv-block"));

        assertThat(response.status()).isEqualTo("BLOCKED");
        assertThat(response.errorCode()).isEqualTo("SQL_BLOCKED");
        verify(queryService, times(0)).execute(anyString());
        verify(sqlGenerator, times(1)).generateSql(anyString(), anyString());
    }

    @Test
    void secondTurnGetsHistoryInPrompt() {
        when(sqlGenerator.generateSql(anyString(), anyString()))
                .thenReturn(gen("SELECT COUNT(*) AS cnt FROM orders"))
                .thenReturn(gen("SELECT COUNT(*) AS cnt FROM orders WHERE status = 'PAID'"));
        when(queryService.execute(anyString()))
                .thenReturn(new QueryResult(List.of("cnt"), List.of(Map.of("cnt", 5)), false));

        askService.ask(new AskRequest("有效订单数是多少？", "conv-history"));
        askService.ask(new AskRequest("只看已支付的呢？", "conv-history"));

        verify(sqlGenerator, times(1)).generateSql(anyString(), contains("只看已支付的呢？"));
        verify(sqlGenerator, times(1)).generateSql(anyString(), contains("已执行的 SQL"));
        assertThat(conversationStore.recent("conv-history")).hasSize(2);
    }

    private static GenerationResult gen(String sql) {
        return new GenerationResult(sql, 10, 5, 15);
    }
}
