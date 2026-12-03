package org.huangry.colorful.geo.presentation.controller;

import org.huangry.colorful.geo.application.content.ContentOptimizationBusiness;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
import org.huangry.colorful.geo.application.content.model.ContentOptimizationRecordDetail;
import org.huangry.colorful.geo.domain.model.ContentOptimizationRecord;
import org.huangry.colorful.geo.infrastructure.common.exceptions.ContentOptimizationException;
import org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 内容优化接口路由测试；确保页面使用的新路径能到达对应业务入口。
 */
class ContentOptimizationControllerTest {

    private ContentOptimizationBusiness optimizationBusiness;
    private MockMvc mockMvc;

    /** 每个用例独立创建优化业务替身，不调用大模型或数据库。 */
    @BeforeEach
    void setUp() {
        optimizationBusiness = mock(ContentOptimizationBusiness.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ContentOptimizationController(optimizationBusiness))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    /** 新建优化使用当前优化路径。 */
    @Test
    void 新建优化使用当前路径() throws Exception {
        when(optimizationBusiness.optimizeAndSave(any()))
                .thenReturn(ContentOptimizationRecord.builder().id(7L).build());
        mockMvc.perform(post("/content-optimize/optimize")
                        .contentType("application/json")
                        .content("{\"title\":\"标题\",\"content\":\"正文\"}"))
                .andExpect(status().isCreated());

        verify(optimizationBusiness).optimizeAndSave(any());
    }

    /** 列表路径保留分页参数。 */
    @Test
    void 优化列表使用当前路径() throws Exception {
        when(optimizationBusiness.listContentOptimizationRecords(0, 20))
                .thenReturn(new PageResponse<>(List.of(), 0, 0, 20));

        mockMvc.perform(get("/content-optimize/list"))
                .andExpect(status().isOk());

        verify(optimizationBusiness).listContentOptimizationRecords(0, 20);
    }

    /** 详情路径的 ID 是优化记录 ID。 */
    @Test
    void 优化详情使用当前路径() throws Exception {
        when(optimizationBusiness.getContentOptimizationRecord(7L))
                .thenReturn(new ContentOptimizationRecordDetail(
                        ContentOptimizationRecord.builder().id(7L).build(), List.of()));
        mockMvc.perform(get("/content-optimize/detail/7"))
                .andExpect(status().isOk());

        verify(optimizationBusiness).getContentOptimizationRecord(7L);
    }

    /** 输入不满足优化条件：全局处理返回 400，原因是业务写的中文，页面直接显示。 */
    @Test
    void 优化被拒时返回400和拒绝原因() throws Exception {
        when(optimizationBusiness.optimizeAndSave(any()))
                .thenThrow(new IllegalArgumentException("统计、来源或引文优化必须提供可核验的参考资料"));

        postOptimize()
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("统计、来源或引文优化必须提供可核验的参考资料"));
    }

    /** 连不上模型网关：返回 502 和连接提示，不带下层异常原文。 */
    @Test
    void 模型网关连接失败时返回502和连接提示() throws Exception {
        when(optimizationBusiness.optimizeAndSave(any())).thenThrow(new ContentOptimizationException("内容优化调用大模型失败",
                new LLMClientException("大模型远程调用失败", new ConnectException("Connection refused: gateway.invalid:443"))));

        postOptimize()
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(containsString("无法连接模型网关")))
                .andExpect(content().string(not(containsString("gateway.invalid"))));
    }

    /** 模型响应超时：返回 502 和超时提示。 */
    @Test
    void 模型响应超时时返回502和超时提示() throws Exception {
        when(optimizationBusiness.optimizeAndSave(any())).thenThrow(new ContentOptimizationException("内容优化调用大模型失败",
                new LLMClientException("大模型远程调用失败", new HttpTimeoutException("request timed out"))));

        postOptimize()
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(containsString("模型响应超时")));
    }

    /** 模型返回空正文：属于模型失败，返回 502，不当成输入错误返回 400。 */
    @Test
    void 模型返回空正文时返回502() throws Exception {
        when(optimizationBusiness.optimizeAndSave(any()))
                .thenThrow(new ContentOptimizationException("大模型未返回优化后的内容"));

        postOptimize()
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(containsString("大模型未返回优化后的内容")));
    }

    /**
     * 提交一次「优化并保存」。
     *
     * @return 请求结果，供断言状态和失败原因
     */
    private ResultActions postOptimize() throws Exception {
        return mockMvc.perform(post("/content-optimize/optimize")
                .contentType("application/json")
                .content("{\"title\":\"标题\",\"content\":\"正文\"}"));
    }
}
