package org.huangry.colorful.geo.diagnosis.domain.service.report.content.dimension;

import org.huangry.colorful.geo.diagnosis.domain.service.GeoDiagnosisReportService.ReportAnswer;
import org.huangry.colorful.geo.diagnosis.domain.service.report.content.dimension.DimensionNormalizer.DimensionNormalization;
import org.huangry.colorful.geo.llm.infrastructure.client.LLMClient;
import org.huangry.colorful.geo.llm.infrastructure.client.model.LLMResponse;
import org.huangry.colorful.geo.common.exceptions.llm.LLMClientException;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisReportResultAnalysisEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisTaskResultEntity;
import org.huangry.colorful.geo.llm.infrastructure.repository.entity.GeoLlmChannelEntity;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 维度归一：没有维度时不调用模型也不算失败；调用失败或输出损坏时维度保持原名并标记失败；模型返回映射时按映射合并。 */
class DimensionNormalizerTest {
    private final LLMClient llmClient = mock(LLMClient.class);
    private final GeoLlmChannelEntity channel = new GeoLlmChannelEntity();
    private final DimensionNormalizer normalizer = normalizer();
    /** 测试用的合并同义维度模板，只保留两个变量，检查取值是否填对。 */
    private static final String TEMPLATE = "合并下列维度，用{{reportLanguage}}书写：\n{{dimensions}}";

    /** 没有维度时不调用模型，结果为空映射且不算失败。 */
    @Test
    void shouldSkipModelWhenNoDimensions() {
        assertEquals(new DimensionNormalization(Map.of(), false), normalizer.normalizeDimensions(List.of(), channel, 9L, "中文", TEMPLATE));
        verifyNoInteractions(llmClient);
    }

    /** 模型调用失败：维度原样返回并标记失败，由执行器决定是否暂停报告。 */
    @Test
    void shouldKeepOriginalNamesAndMarkFailedWhenModelFails() {
        when(llmClient.query(any(), same(channel))).thenThrow(new LLMClientException("调用失败"));

        assertEquals(new DimensionNormalization(Map.of("价格偏高", "价格偏高"), true),
                normalizer.normalizeDimensions(answersWithDimension(), channel, 9L, "中文", TEMPLATE));
    }

    /** 模型输出不是 JSON：同样保持原名并标记失败，不再当作归一成功。 */
    @Test
    void shouldMarkFailedWhenModelOutputIsCorrupted() {
        when(llmClient.query(any(), same(channel))).thenReturn(new LLMResponse("不是 JSON", List.of()));

        assertEquals(new DimensionNormalization(Map.of("价格偏高", "价格偏高"), true),
                normalizer.normalizeDimensions(answersWithDimension(), channel, 9L, "中文", TEMPLATE));
    }

    /** 模型返回归一结果时按映射合并同义维度；归一名称按报告语言书写，调用不联网。 */
    @Test
    void shouldNormalizeDimensionsFromModelOutput() {
        when(llmClient.query(any(), same(channel))).thenReturn(new LLMResponse("{\"价格偏高\":\"Price\"}", List.of()));

        assertEquals(new DimensionNormalization(Map.of("价格偏高", "Price"), false),
                normalizer.normalizeDimensions(answersWithDimension(), channel, 9L, "英语", TEMPLATE));
        verify(llmClient).query(argThat(request -> request.prompt().equals("合并下列维度，用英语书写：\n价格偏高") && !request.enableWebSearch()), same(channel));
    }

    /** @return 一条判定成功、带“价格偏高”保留意见的回答 */
    private List<ReportAnswer> answersWithDimension() {
        var analysis = new GeoDiagnosisReportResultAnalysisEntity();
        analysis.setStatus("SUCCEEDED");
        analysis.setPoints("[{\"type\":\"RESERVATION\",\"dimension\":\"价格偏高\",\"quote\":\"贵\"}]");
        return List.of(new ReportAnswer(analysis, new GeoDiagnosisTaskResultEntity()));
    }

    /** @return 使用真实提示词组件与模型替身的维度归一 */
    private DimensionNormalizer normalizer() {
        var normalizer = new DimensionNormalizer();
        ReflectionTestUtils.setField(normalizer, "llmClient", llmClient);
        ReflectionTestUtils.setField(normalizer, "dimensionPrompt", new DimensionPrompt());
        return normalizer;
    }
}
