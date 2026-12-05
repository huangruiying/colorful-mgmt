package org.huangry.colorful.geo.domain.service.project;

import org.huangry.colorful.geo.domain.model.ProjectProfileSuggestion;
import org.huangry.colorful.geo.infrastructure.client.llm.LLMClient;
import org.huangry.colorful.geo.infrastructure.client.llm.model.LLMQueryRequest;
import org.huangry.colorful.geo.infrastructure.client.llm.model.LLMResponse;
import org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 智能创建的资料推荐：默认渠道、不联网，名称和官网作为 JSON 数据填进提示词，候选逐字段整理，没有可用候选时失败。 */
class ProjectProfileSuggestServiceTest {
    private ProjectProfileSuggestService service;
    private LLMClient client;

    @BeforeEach
    void setUp() {
        service = new ProjectProfileSuggestService();
        client = mock(LLMClient.class);
        ReflectionTestUtils.setField(service, "llmClient", client);
    }

    /** 按优先级选默认渠道、不联网；名称去空白后以 JSON 字符串写进提示词，引号被转义，不会提前结束数据。 */
    @Test
    void shouldQueryDefaultChannelWithoutWebSearchAndQuoteInputs() {
        answer("{\"industry\":[\"移动照明\"]}");

        service.suggestProfile("  Olight \"傲雷\" ", "https://olight.example");

        ArgumentCaptor<LLMQueryRequest> request = ArgumentCaptor.forClass(LLMQueryRequest.class);
        verify(client).query(request.capture());
        assertNull(request.getValue().channelCode());
        assertNull(request.getValue().modelName());
        assertFalse(request.getValue().enableWebSearch());
        assertTrue(request.getValue().prompt().endsWith("项目名称：\"Olight \\\"傲雷\\\"\"\n官网地址：\"https://olight.example\"\n"),
                request.getValue().prompt());
        assertFalse(request.getValue().prompt().contains("{{"), "提示词里还有没填的变量");
    }

    /** 候选去空白、不区分大小写去重，丢掉空白、非文本和超长的；别名去掉项目名称本身；缺失或不是数组的字段给空列表；整份包在代码围栏里也能解析。 */
    @Test
    void shouldCleanCandidatesFieldByField() {
        answer("```json\n{\"industry\":[\" 移动照明 \",\"LED 手电筒\",\"led 手电筒\",\"\",3,null,\"" + "长".repeat(201) + "\"],"
                + "\"aliases\":[\"olight\",\"傲雷\"],\"competitors\":\"Fenix\",\"keywords\":[]}\n```");

        ProjectProfileSuggestion suggestion = service.suggestProfile("Olight", "https://olight.example");

        assertEquals(List.of("移动照明", "LED 手电筒"), suggestion.industry());
        assertEquals(List.of("傲雷"), suggestion.aliases());
        assertEquals(List.of(), suggestion.competitors());
        assertEquals(List.of(), suggestion.coreFeatures());
        assertEquals(List.of(), suggestion.keywords());
    }

    /** 每个字段按上限截取前几条，保持模型给出的顺序：关键词最多 15 条、目标语言最多 4 条。 */
    @Test
    void shouldKeepAtMostTheFieldLimit() {
        String keywords = IntStream.rangeClosed(1, 20).mapToObj(index -> "\"问题" + index + "\"").reduce((a, b) -> a + "," + b).orElseThrow();
        answer("{\"keywords\":[" + keywords + "],\"targetLanguage\":[\"中文\",\"英语\",\"日语\",\"德语\",\"法语\"]}");

        ProjectProfileSuggestion suggestion = service.suggestProfile("Olight", "https://olight.example");

        assertEquals(15, suggestion.keywords().size());
        assertEquals("问题1", suggestion.keywords().get(0));
        assertEquals("问题15", suggestion.keywords().get(14));
        assertEquals(List.of("中文", "英语", "日语", "德语"), suggestion.targetLanguage());
    }

    /** 不是 JSON 对象（数组、正文后带解释、不是 JSON）都按格式错误失败，原因链里带解析异常，供接口归类提示。 */
    @Test
    void shouldRejectOutputThatIsNotJsonObject() {
        for (String content : List.of("[\"移动照明\"]", "{\"industry\":[\"移动照明\"]} 以上是推荐", "抱歉，我不了解这个品牌")) {
            answer(content);
            LLMClientException failure = assertThrows(LLMClientException.class,
                    () -> service.suggestProfile("Olight", "https://olight.example"), content);
            assertNotNull(failure.getCause(), content);
        }
    }

    /** 十个字段都没有可用候选时失败，不返回一份空推荐冒充成功。 */
    @Test
    void shouldRejectOutputWithoutAnyUsableCandidate() {
        answer("{\"industry\":[],\"aliases\":[\"Olight\"],\"keywords\":[\"  \"]}");

        assertThrows(LLMClientException.class, () -> service.suggestProfile("Olight", "https://olight.example"));
    }

    /** 名称为空或超过 200 字符时拒绝，不调用模型。 */
    @Test
    void shouldRejectInvalidNameWithoutCallingModel() {
        for (String name : List.of("", "   ", "名".repeat(201))) {
            assertThrows(IllegalArgumentException.class, () -> service.suggestProfile(name, "https://olight.example"));
        }
        assertThrows(IllegalArgumentException.class, () -> service.suggestProfile(null, "https://olight.example"));
        verifyNoInteractions(client);
    }

    /** @param content 模型这次返回的正文 */
    private void answer(String content) {
        when(client.query(any(LLMQueryRequest.class))).thenReturn(LLMResponse.withoutCitations(content));
    }
}
