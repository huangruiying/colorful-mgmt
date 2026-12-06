package org.huangry.colorful.geo.boot.presentation.controller;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.browser.infrastructure.client.playwright.takeover.BrowserTakeover;
import org.huangry.colorful.geo.browser.infrastructure.client.playwright.takeover.BrowserTakeoverFrame;
import org.huangry.colorful.geo.browser.infrastructure.client.playwright.takeover.BrowserTakeoverInput;
import org.huangry.colorful.geo.browser.infrastructure.client.playwright.takeover.BrowserTakeoverRegistry;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * <pre>
 * 浏览器人工接管窗口的接口：管理页发现待接管、取服务器页面画面、转发用户操作和放弃接管
 *
 * 负责：
 * - GET /browser/takeovers 列出等待中的接管，GET /browser/takeovers/{takeoverId}/frame 取服务器页面的最新画面
 * - POST /browser/takeovers/{takeoverId}/inputs 转发一批用户操作，POST /browser/takeovers/{takeoverId}/abandon 放弃接管
 *
 * 核心入口：
 * - listTakeovers()：各管理页都引入的接管弹窗脚本（shared/browser-takeover.js）定时调用，发现待接管后弹出窗口
 * - getTakeoverFrame(...)、addTakeoverInputs(...)、abandonTakeover(...)：接管窗口打开后取画面、转发操作，用户放弃时调用
 *
 * 约束：
 * - 接管记录只在内存登记表中；已结束或不存在的接管返回 404，窗口据此关闭
 * - 画面与操作不写日志
 *
 * 不负责：
 * - 登记接管、截图和把操作送进服务器页面（BrowserTakeoverRegistry 及 takeover 包）
 * - 什么时候需要人工、怎样算完成（各接管场景，如人工验证 HumanVerificationTakeover）
 * </pre>
 */
@RestController
@RequestMapping("/browser/takeovers")
public class MgmtBrowserTakeoverController {

    @Resource
    private BrowserTakeoverRegistry registry;

    /**
     * 等待中的人工接管列表，按登记先后排序。
     *
     * @return 待接管记录，没有时为空列表
     */
    @GetMapping
    public List<BrowserTakeoverResponse> listTakeovers() {
        return registry.listTakeovers().stream().map(MgmtBrowserTakeoverController::toResponse).toList();
    }

    /**
     * 取服务器页面的最新一帧画面；首次调用后服务器才开始截图。
     *
     * @param takeoverId 接管标识
     * @return 最新画面；第一帧还没到时返回 204
     */
    @GetMapping("/{takeoverId}/frame")
    public ResponseEntity<BrowserTakeoverFrame> getTakeoverFrame(@PathVariable("takeoverId") String takeoverId) {
        return registry.getTakeover(takeoverId).readLatestFrame()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /**
     * 转发窗口攒下的一批鼠标、滚轮或键盘操作到服务器页面，按提交顺序、按用户操作时的时间间隔执行。
     *
     * @param takeoverId 接管标识
     * @param inputs 一批用户操作，按发生先后排列；任一不合法或积压过多时整批拒绝，返回 400
     */
    @PostMapping("/{takeoverId}/inputs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addTakeoverInputs(@PathVariable("takeoverId") String takeoverId,
                                  @RequestBody List<BrowserTakeoverInput> inputs) {
        registry.getTakeover(takeoverId).addInputs(inputs);
    }

    /**
     * 放弃接管；原业务随即结束等待并按失败处理。
     *
     * @param takeoverId 接管标识
     */
    @PostMapping("/{takeoverId}/abandon")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void abandonTakeover(@PathVariable("takeoverId") String takeoverId) {
        registry.getTakeover(takeoverId).abandon();
    }

    /**
     * 转成页面展示用的接管信息，不含画面和操作。
     *
     * @param takeover 接管记录
     * @return 接口响应
     */
    private static BrowserTakeoverResponse toResponse(BrowserTakeover takeover) {
        return new BrowserTakeoverResponse(takeover.getTakeoverId(), takeover.getTitle(), takeover.getReason(),
                takeover.getStartedAt(), takeover.getExpiresAt());
    }

    /**
     * 一条等待中的人工接管。
     *
     * @param takeoverId 接管标识（随机串，非数据库 ID）
     * @param title 接管对象，如“搜狐号 · 预发布”
     * @param reason 需要人工的原因
     * @param startedAt 登记时间
     * @param expiresAt 等待期限，到期后原业务按超时失败
     */
    public record BrowserTakeoverResponse(String takeoverId, String title, String reason,
                                          Instant startedAt, Instant expiresAt) { }
}
