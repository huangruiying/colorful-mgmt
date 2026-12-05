package org.huangry.colorful.geo.presentation.controller;

import org.huangry.colorful.geo.application.project.ProjectBusiness;
import org.huangry.colorful.geo.application.project.ProjectDeletionBusiness;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
import org.huangry.colorful.geo.application.project.model.ProjectInfoResponse;
import org.huangry.colorful.geo.application.project.model.ProjectProfileSuggestionResponse;
import org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import java.util.NoSuchElementException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 项目 HTTP 契约回归；创建返回 201 与标识，查询采用零起始分页，输入错误返回 400，删除返回 204 或 404。 */
class ProjectControllerTest {
    private final ProjectBusiness business = mock(ProjectBusiness.class);
    private final ProjectDeletionBusiness deletionBusiness = mock(ProjectDeletionBusiness.class);
    private final MockMvc mvc = createMvc();

    /** 单独构造接口并注入业务替身，不启动数据库。 */
    private MockMvc createMvc() {
        var controller = new MgmtProjectInfoController();
        ReflectionTestUtils.setField(controller, "projectBusiness", business);
        ReflectionTestUtils.setField(controller, "projectDeletionBusiness", deletionBusiness);
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    /** 成功创建返回可用于任务关联的项目 ID。 */
    @Test
    void shouldReturnCreatedProjectId() throws Exception {
        ProjectInfoResponse project = new ProjectInfoResponse(); project.setId(8L); project.setName("产品");
        when(business.createProject(any())).thenReturn(project);
        mvc.perform(post("/projects").contentType("application/json").content("{\"name\":\"产品\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(8));
    }

    /** 查询默认条件和业务参数错误都有稳定响应。 */
    @Test
    void shouldReturnPageAndReadableValidationError() throws Exception {
        when(business.listProjects(null, 0, 20)).thenReturn(new PageResponse<>(List.of(), 0, 0, 20));
        mvc.perform(get("/projects")).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        when(business.createProject(any())).thenThrow(new IllegalArgumentException("请填写项目名称"));
        mvc.perform(post("/projects").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("请填写项目名称"));
    }

    /** 推荐资料返回各字段候选；模型返回格式不对时 502 并给出可操作的提示，不透出模型原文。 */
    @Test
    void shouldReturnSuggestionsAndExplainModelFailures() throws Exception {
        var suggestion = new ProjectProfileSuggestionResponse();
        suggestion.setIndustry(List.of("移动照明"));
        when(business.suggestProjectProfile(any())).thenReturn(suggestion);
        mvc.perform(post("/projects/profile-suggestions").contentType("application/json").content("{\"name\":\"Olight\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.industry[0]").value("移动照明"));

        when(business.suggestProjectProfile(any())).thenThrow(
                new LLMClientException("项目资料推荐结果格式不符合要求", new IllegalArgumentException("模型原文：抱歉")));
        mvc.perform(post("/projects/profile-suggestions").contentType("application/json").content("{}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("模型返回的推荐格式不符合要求，请重试；多次失败可在模型列表调大该渠道的输出 token 上限"));
    }

    /** 删除成功返回无正文的 204，项目不存在返回 404 ProblemDetail。 */
    @Test
    void shouldReturnNoContentAfterDeleteAndNotFoundForMissingProject() throws Exception {
        mvc.perform(delete("/projects/8")).andExpect(status().isNoContent());
        verify(deletionBusiness).deleteProject(8L);
        doThrow(new NoSuchElementException("项目不存在")).when(deletionBusiness).deleteProject(9L);
        mvc.perform(delete("/projects/9"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("项目不存在"));
    }
}
