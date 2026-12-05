// 独立 Playwright 登录页：只展示平台状态和扫码截图，不读取或展示数据库 Cookie。
const baseUrl = '/admin/browser-login/platforms';
const request = window.AdminHttp.requestJson;
const platformRows = document.getElementById('platform-rows');
const notice = document.getElementById('notice');
const loginTask = document.getElementById('login-task');
const scanPreview = document.getElementById('scan-preview');
const scanPlaceholder = document.getElementById('scan-placeholder');
const scanPlaceholderText = document.getElementById('scan-placeholder-text');
const loginScreenshot = document.getElementById('login-screenshot');
const loginFailureScreenshot = document.getElementById('login-failure-screenshot');
const loginFeedback = document.getElementById('login-feedback');
const platformAgreementLinks = {
    BAIJIAHAO: ['https://baijiahao.baidu.com/docs/#/markdownsingle/BaiJiaHaoFuWuXieYi', '《百家号用户协议》'],
    SOHU: ['https://mp.sohu.com/baike#/dashboard?id=435536343', '《搜狐号用户服务协议》'],
    EASTMONEY: ['https://mp.eastmoney.com/', '在东方财富登录页查看《隐私政策》和《服务协议》'],
    TOUTIAO: ['https://mp.toutiao.com/profile_v3_public/public/protocol/agreement', '《头条号用户协议》'],
    NETEASE: ['https://hc.reg.163.com/iTerm/doc.html?id=542', '《网易服务条款》']
};
let activePlatform = null;
let platformNames = {};
/** 正在检测的平台；列表重绘时据此保持按钮禁用，防止重复点击。刷新页面即清空。 */
const checkingPlatforms = new Set();
let platformLoginMethods = {};
let platformScanMethods = {};
let activeScanMethod = 'PLATFORM_APP';
let loginGeneration = 0;
let pollTimer = null;
let polling = false;
let loginBusy = false;
let loginPageFailed = false;
let cancelPending = false;
let loginMode = 'qr';
let pollAbortController = null;

function showNotice(message) {
    notice.textContent = message;
    notice.hidden = !message;
}

function statusText(status) {
    return {
        NOT_SUPPORTED: '未接入', NOT_LOGGED_IN: '未登录', LOGIN_PENDING: '等待登录',
        LOGGED_IN: '已登录', EXPIRED: '已失效', UNKNOWN: '无法确认', NOT_STARTED: '未启动'
    }[status] || status;
}

// 接入状态只依据服务端已保存的账号核验结果，不能把打开登录页当成验证完成。
function integrationText(platform) {
    if (!platform.supported) return '待接入';
    return platform.validatedLogin ? '已验证' : '待验证';
}

// 只统计已开放浏览器登录的平台；未接入项不参与登录状态分组。
function renderLoginSummary(platforms) {
    const connected = platforms.filter(platform => platform.supported);
    const loggedIn = connected.filter(platform => platform.status === 'LOGGED_IN').length;
    const notLoggedIn = connected.filter(platform =>
        platform.status === 'NOT_LOGGED_IN' || platform.status === 'EXPIRED').length;
    document.getElementById('total-count').textContent = connected.length;
    document.getElementById('logged-in-count').textContent = loggedIn;
    document.getElementById('not-logged-in-count').textContent = notLoggedIn;
    document.getElementById('unknown-count').textContent = connected.length - loggedIn - notLoggedIn;
}

/** 读取平台登录状态和支持的方式，更新列表及概览；不读取数据库会话内容。 */
async function loadPlatforms() {
    try {
        const platforms = await request(baseUrl + '/login-statuses');
        rememberPlatforms(platforms);
        renderLoginSummary(platforms);
        platformRows.replaceChildren(...platforms.map(platformRow), emptyFilterRow());
        filterPlatformRows();
        showNotice('');
    } catch (error) {
        showNotice(error.message);
    }
}

/** 记下各平台的名称、登录方式和扫码方式，打开登录窗口时按平台取用。 */
function rememberPlatforms(platforms) {
    platformNames = Object.fromEntries(platforms.map(platform => [platform.platformType, platform.platformName]));
    platformLoginMethods = Object.fromEntries(platforms.map(platform =>
        [platform.platformType, platform.loginMethods || []]));
    platformScanMethods = Object.fromEntries(platforms.map(platform =>
        [platform.platformType, platform.scanMethods || []]));
}

/** 列表里的一行平台：名称、接入状态、登录状态、账号、上次检测时间和操作。 */
function platformRow(platform) {
    const row = document.createElement('tr');
    // 列表筛选按实际登录状态区分未登录和已失效；未接入单独展示。
    row.dataset.filterStatus = !platform.supported ? 'NOT_SUPPORTED'
        : ['LOGGED_IN', 'NOT_LOGGED_IN', 'EXPIRED'].includes(platform.status)
            ? platform.status : 'UNKNOWN';
    const integrationStyle = !platform.supported ? 'status-unknown'
        : platform.validatedLogin ? 'status-logged-in' : 'integration-pending';
    const statusStyle = {
        LOGGED_IN: 'status-logged-in', NOT_LOGGED_IN: 'status-not-logged-in',
        EXPIRED: 'status-not-logged-in'
    }[platform.status] || 'status-unknown';
    row.append(textCell(platform.platformName), badgeCell(integrationText(platform), integrationStyle),
        badgeCell(statusText(platform.status), statusStyle), textCell(platform.accountName || '—'),
        textCell(window.AdminFormat.dateTime(platform.lastCheckedAt)), platformActionCell(platform));
    return row;
}

function textCell(text) {
    const cell = document.createElement('td');
    cell.textContent = text;
    return cell;
}

/** 放一个带颜色的状态标签的格子；style 是标签的状态样式类。 */
function badgeCell(text, style) {
    const badge = document.createElement('span');
    badge.className = `status-badge ${style}`;
    badge.textContent = text;
    const cell = document.createElement('td');
    cell.append(badge);
    return cell;
}

/** 已接入的平台可以登录（已登录时为重新登录）和检测，检测中或未登录时检测不可点；未接入的写“待接入”。 */
function platformActionCell(platform) {
    const action = document.createElement('td');
    if (!platform.supported) {
        action.textContent = '待接入';
        return action;
    }
    const loginButton = document.createElement('button');
    loginButton.textContent = platform.status === 'LOGGED_IN' ? '重新登录' : '登录';
    loginButton.addEventListener('click', () => startLogin(platform.platformType));
    const checkButton = document.createElement('button');
    const checking = checkingPlatforms.has(platform.platformType);
    checkButton.textContent = checking ? '检测中…' : '检测';
    checkButton.disabled = checking || platform.status === 'NOT_LOGGED_IN';
    checkButton.addEventListener('click', () => checkLogin(platform.platformType, checkButton));
    action.append(loginButton, checkButton);
    return action;
}

/** 列表末尾固定一行“暂无符合该状态的平台”，筛选后一个平台都不显示时才露出来（见 filterPlatformRows）。 */
function emptyFilterRow() {
    const emptyCell = document.createElement('td');
    emptyCell.colSpan = 6;
    emptyCell.textContent = '暂无符合该状态的平台';
    const emptyRow = document.createElement('tr');
    emptyRow.append(emptyCell);
    return emptyRow;
}

function filterPlatformRows() {
    const status = document.getElementById('status-filter').value;
    const rows = [...platformRows.children];
    let visibleCount = 0;
    for (const row of rows.slice(0, -1)) {
        row.hidden = status !== 'ALL' && row.dataset.filterStatus !== status;
        if (!row.hidden) visibleCount++;
    }
    rows.at(-1).hidden = visibleCount > 0;
}

function stopPolling() {
    if (pollTimer) clearInterval(pollTimer);
    pollTimer = null;
    pollAbortController?.abort();
}

function startPolling() {
    stopPolling();
    if (activePlatform) pollTimer = setInterval(refreshLogin, 3000);
}

function selectLoginMode(mode) {
    loginMode = mode;
    for (const button of document.querySelectorAll('[data-login-mode]')) {
        button.classList.toggle('selected', button.dataset.loginMode === mode);
    }
    for (const panel of document.querySelectorAll('[data-login-panel]')) {
        panel.hidden = panel.dataset.loginPanel !== mode;
    }
    // 非扫码模式隐藏整个图片区并清空图片；后续轮询也不再填入二维码。
    scanPreview.hidden = mode !== 'qr';
    if (mode !== 'qr') document.getElementById('douyin-verification').hidden = true;
    if (scanPreview.hidden) {
        loginScreenshot.hidden = true;
        loginScreenshot.removeAttribute('src');
    }
    const retryButton = document.getElementById('refresh-login');
    retryButton.hidden = mode !== 'qr';
    retryButton.textContent = '刷新扫码图片';
}

// 切换登录方式时先释放旧会话，防止旧二维码仍能完成本次登录。
async function switchLoginMode(mode) {
    if (loginBusy || mode === loginMode || !activePlatform) return;
    if (loginPageFailed) return startLogin(activePlatform, platformScanMethods[activePlatform]?.[0] || 'PLATFORM_APP', mode);
    if (mode === 'qr') {
        const scanMethod = platformScanMethods[activePlatform]?.[0];
        if (scanMethod) return startLogin(activePlatform, scanMethod, 'qr');
        return;
    }
    // 表单平台从第三方扫码返回时要重开自己的表单浏览器；短信和密码之间仍共用当前页面。
    if (activePlatform !== 'ZHIHU') {
        if (loginMode === 'qr') return startLogin(activePlatform, 'PLATFORM_APP', mode);
        stopPolling();
        selectLoginMode(mode);
        loginFeedback.textContent = mode === 'sms' ? '请输入手机号并获取验证码。' : '请输入账号和密码。';
        return;
    }
    ++loginGeneration;
    stopPolling();
    selectLoginMode(mode);
    setLoginBusy(true);
    loginFeedback.textContent = '正在取消上一次登录…';
    try {
        await request(`${baseUrl}/${activePlatform}/login/cancel`, { method: 'POST' });
        loginFeedback.textContent = mode === 'sms' ? '请输入手机号并获取验证码。' : '请输入账号和密码。';
    } catch (error) {
        loginFeedback.textContent = error.message;
        activePlatform = null;
        loginTask.close();
        showNotice(`取消旧登录失败，请重新打开登录窗口：${error.message}`);
    } finally {
        setLoginBusy(false);
    }
}

// 登录操作串行进行，避免取消旧会话时同时创建新会话。
function setLoginBusy(busy) {
    loginBusy = busy || cancelPending;
    for (const control of loginTask.querySelectorAll('button, input')) {
        if (control.id !== 'cancel-login' && control.id !== 'login-close') control.disabled = loginBusy;
    }
}

function selectScanMethod(scanMethod) {
    activeScanMethod = scanMethod;
    for (const button of document.querySelectorAll('[data-scan-method]')) {
        button.classList.toggle('selected', button.dataset.scanMethod === scanMethod);
    }
    const nativeScanner = {
        WECHAT_OFFICIAL_ACCOUNT: '微信', WOSHIPM: '微信', CTO_51: '微信', ZHIHU: '知乎 App', JUEJIN: '稀土掘金 App',
        WEIBO: '微博 App', BILIBILI: '哔哩哔哩客户端', TOUTIAO: '今日头条 App',
        XIAOHONGSHU: '小红书 App', DOUYIN: '抖音 App'
    }[activePlatform] || `${platformNames[activePlatform]} App`;
    const scanner = { PLATFORM_APP: nativeScanner, WECHAT: '微信', QQ: 'QQ' }[scanMethod];
    const platformName = platformNames[activePlatform];
    document.getElementById('scan-instruction').textContent =
        `使用${scanner}扫描下方二维码，登录${platformName}账号。`;
    loginScreenshot.alt = `${scanner}登录${platformName}二维码`;
}

function renderProgress(progress) {
    loginFeedback.classList.toggle('login-feedback-error', false);
    const platformName = platformNames[activePlatform] || activePlatform;
    const interactionHint = {
        WAITING_FOR_THIRD_PARTY: `请在手机上完成${activeScanMethod === 'WECHAT' ? '微信' : 'QQ'}扫码和授权；${platformName}登录尚未完成。`,
        RETURNED_TO_PLATFORM: `授权页面已返回${platformName}，正在核验账号。`,
        INTERACTION_WINDOW_CLOSED: `授权窗口已关闭，但未检测到${platformName}登录；请重新扫码。`,
        DOUYIN_IDENTITY_VERIFICATION: '抖音要求再次验证身份，请选择下方短信验证方式。',
        DOUYIN_SMS_CODE: '请填写抖音发送的身份验证码；提交后继续等待账号核验。',
        DOUYIN_SEND_SMS: '请按抖音页面提示从手机发送验证短信，完成后等待账号核验。'
    }[progress.interactionStage];
    const douyinStage = activePlatform === 'DOUYIN' && loginMode === 'qr'
        && progress.interactionStage?.startsWith('DOUYIN_');
    document.getElementById('douyin-verification').hidden = !douyinStage;
    document.getElementById('douyin-verification-methods').hidden =
        progress.interactionStage !== 'DOUYIN_IDENTITY_VERIFICATION';
    document.getElementById('douyin-verification-code-form').hidden =
        progress.interactionStage !== 'DOUYIN_SMS_CODE';
    loginFeedback.textContent = interactionHint ||
        `${platformName}：${statusText(progress.status)}${progress.accountName ? ` · ${progress.accountName}` : ''}`;
    if (progress.screenshotBase64 && loginMode === 'qr') {
        const screenshotSource = `data:image/png;base64,${progress.screenshotBase64}`;
        if (loginScreenshot.src !== screenshotSource) {
            scanPlaceholder.hidden = false;
            scanPlaceholderText.textContent = '正在加载扫码图片…';
            loginScreenshot.hidden = true;
            loginScreenshot.src = screenshotSource;
        }
    }
    if (progress.status === 'LOGGED_IN' || progress.status === 'EXPIRED' || progress.status === 'NOT_STARTED') {
        stopPolling();
        loginTask.close();
        scanPreview.hidden = true;
        loginScreenshot.removeAttribute('src');
        activePlatform = null;
        loadPlatforms().then(() => showNotice(`${platformName}：${statusText(progress.status)}${progress.accountName ? ` · ${progress.accountName}` : ''}`));
    }
}

// 二维码失效后可能显示授权页面截图，按原尺寸缩放方便查看后续提示。
loginScreenshot.addEventListener('load', () => {
    if (loginMode !== 'qr' || !activePlatform || scanPreview.hidden) return;
    loginScreenshot.classList.toggle('full-page', loginScreenshot.naturalWidth > 500);
    scanPlaceholder.hidden = true;
    loginScreenshot.hidden = false;
});
loginScreenshot.addEventListener('error', () => {
    if (loginMode !== 'qr' || !activePlatform || scanPreview.hidden) return;
    loginScreenshot.hidden = true;
    scanPlaceholder.hidden = false;
    scanPlaceholderText.textContent = '扫码图片加载失败，请点击“刷新扫码图片”重试。';
});

/** 在选定平台开启登录页；旧读取失效后展示新进度，扫码模式才启动结果轮询。 */
async function startLogin(platform, scanMethod = 'PLATFORM_APP', requestedMode) {
    if (loginBusy) return;
    scanMethod = supportedScanMethod(platform, scanMethod);
    setLoginBusy(true);
    const generation = ++loginGeneration;
    try {
        stopPolling();
        showNotice('');
        activePlatform = platform;
        const mode = prepareLoginDialog(platform, scanMethod, requestedMode);
        if (!loginTask.open) loginTask.showModal();
        if (needsPlatformAgreement(platform, mode, scanMethod)) {
            scanPlaceholderText.textContent = '请先勾选上方协议，再点击“刷新扫码图片”';
            loginFeedback.textContent = `请先阅读并同意${platformNames[platform]}用户协议。`;
            return;
        }
        const progress = await request(`${baseUrl}/${platform}/login${loginQuery(mode, scanMethod)}`, { method: 'POST' });
        if (generation !== loginGeneration) return;
        loginPageFailed = false;
        renderProgress(progress);
        if (mode === 'qr') startPolling();
    } catch (error) {
        if (generation !== loginGeneration) return;
        showLoginPageFailure(platform, error);
    } finally {
        setLoginBusy(false);
    }
}

// 没有平台 App 扫码的平台（如一点资讯只有微信、QQ），默认改用它实际支持的第一种扫码方式
function supportedScanMethod(platform, scanMethod) {
    const supportedScanMethods = platformScanMethods[platform] || [];
    if (scanMethod === 'PLATFORM_APP' && supportedScanMethods.length && !supportedScanMethods.includes('PLATFORM_APP')) {
        return supportedScanMethods[0];
    }
    return scanMethod;
}

/** 按平台准备登录窗口：标题与说明、平台协议、可选的登录方式与扫码方式，图片区和提示回到“正在加载”；返回本次使用的登录方式。 */
function prepareLoginDialog(platform, scanMethod, requestedMode) {
    document.getElementById('login-title').textContent = `${platformNames[platform] || platform}登录`;
    document.getElementById('login-description').textContent = platform === 'ZHIHU'
        ? '在此完成扫码或输入登录信息；确认登录成功后自动保存会话和账号状态。'
        : '按此平台支持的方式登录；确认账号身份后自动保存会话。';
    const methods = platformLoginMethods[platform] || ['qr'];
    renderPlatformAgreement(platform);
    showAvailableMethods(platform, methods);
    const mode = requestedMode || methods[0];
    selectLoginMode(mode);
    if (methods.includes('qr')) selectScanMethod(scanMethod);
    resetScanPreview(mode);
    return mode;
}

/** 有平台协议的平台显示协议链接；窗口新打开时取消上一次的勾选。 */
function renderPlatformAgreement(platform) {
    document.getElementById('platform-agreement').hidden = !platformAgreementLinks[platform];
    if (!loginTask.open) document.getElementById('agree-to-platform-terms').checked = false;
    if (platformAgreementLinks[platform]) {
        const agreementLink = document.getElementById('platform-agreement-link');
        agreementLink.href = platformAgreementLinks[platform][0];
        agreementLink.textContent = platformAgreementLinks[platform][1];
    }
}

/** 只显示该平台支持的登录方式和扫码方式，只有一种时整组隐藏。 */
function showAvailableMethods(platform, methods) {
    document.getElementById('login-modes').hidden = methods.length < 2;
    for (const button of document.querySelectorAll('[data-login-mode]')) {
        button.hidden = !methods.includes(button.dataset.loginMode);
    }
    const scanMethods = platformScanMethods[platform] || [];
    document.getElementById('scan-methods').hidden = scanMethods.length < 2;
    for (const button of document.querySelectorAll('[data-scan-method]')) {
        button.hidden = !scanMethods.includes(button.dataset.scanMethod);
    }
    document.querySelector('[data-scan-method="PLATFORM_APP"]').textContent =
        platform === 'ZHIHU' ? '知乎 App' : '平台 App';
}

/** 图片区回到“正在加载扫码图片”，清掉上一次的二维码和失败截图；非扫码方式隐藏图片区。 */
function resetScanPreview(mode) {
    scanPreview.hidden = mode !== 'qr';
    scanPlaceholder.hidden = false;
    scanPlaceholderText.textContent = '正在加载扫码图片…';
    loginScreenshot.hidden = true;
    loginScreenshot.removeAttribute('src');
    loginFailureScreenshot.hidden = true;
    loginFailureScreenshot.removeAttribute('src');
    loginFeedback.textContent = mode === 'qr' ? '正在加载扫码图片…' : '正在打开平台登录页…';
    loginFeedback.classList.toggle('login-feedback-error', false);
}

// 微信、QQ 授权须用户先同意平台协议：弹窗先展示协议，勾选后点“刷新扫码图片”再打开授权页
function needsPlatformAgreement(platform, mode, scanMethod) {
    return mode === 'qr' && (scanMethod === 'WECHAT' || scanMethod === 'QQ') && Boolean(platformAgreementLinks[platform])
        && !document.getElementById('agree-to-platform-terms').checked;
}

/** 打开登录页的查询参数：是否已同意平台协议，扫码时再带上扫码方式。 */
function loginQuery(mode, scanMethod) {
    const params = new URLSearchParams({
        agreedToPlatformTerms: document.getElementById('agree-to-platform-terms').checked
    });
    if (mode === 'qr') params.set('scanMethod', scanMethod);
    return `?${params}`;
}

/** 登录页打开失败：停止查询，弹窗里写明原因，按钮改成“重试打开登录页”，页面顶部也提示一次。 */
function showLoginPageFailure(platform, error) {
    stopPolling();
    loginPageFailed = true;
    loginFeedback.textContent = `${platformNames[platform] || platform}登录页打开失败：${error.message}`;
    loginFeedback.classList.toggle('login-feedback-error', true);
    scanPreview.hidden = true;
    loginScreenshot.removeAttribute('src');
    // 服务端附带失败时的登录页截图，直接展示页面卡住的位置（如滑块验证）
    if (error.screenshotBase64) {
        loginFailureScreenshot.src = `data:image/png;base64,${error.screenshotBase64}`;
        loginFailureScreenshot.hidden = false;
    }
    const retryButton = document.getElementById('refresh-login');
    retryButton.hidden = false;
    retryButton.textContent = '重试打开登录页';
    showNotice(`${platformNames[platform] || platform}登录失败：${error.message}`);
}

/** 串行提交登录交互，保留协议勾选要求；发码后不提前轮询登录结果。 */
async function submitLoginAction(path, payload) {
    if (!activePlatform || loginBusy) return;
    if (platformAgreementLinks[activePlatform] && !document.getElementById('agree-to-platform-terms').checked) {
        loginFeedback.textContent = `请先阅读并同意${platformNames[activePlatform]}用户协议。`;
        return;
    }
    if (path === 'sms-code' || path === 'password') {
        payload.agreedToPlatformTerms = document.getElementById('agree-to-platform-terms').checked;
    }
    setLoginBusy(true);
    ++loginGeneration;
    stopPolling();
    loginFeedback.textContent = `正在操作${platformNames[activePlatform] || activePlatform}登录页…`;
    loginFeedback.classList.toggle('login-feedback-error', false);
    try {
        renderProgress(await request(`${baseUrl}/${activePlatform}/login/${path}`, {
            method: 'POST', body: JSON.stringify(payload)
        }));
        // 发码本身不代表开始登录；提交验证码或密码后才查询本次登录结果。
        if (path !== 'sms-code') startPolling();
    } catch (error) {
        loginFeedback.textContent = error.message;
        loginFeedback.classList.toggle('login-feedback-error', true);
    } finally {
        setLoginBusy(false);
    }
}

/** 读取当前登录结果；取消信号和登录代次共同防止旧扫码结果回填。 */
async function refreshLogin() {
    if (!activePlatform || polling) return;
    const platform = activePlatform;
    const generation = loginGeneration;
    polling = true;
    pollAbortController = new AbortController();
    try {
        const progress = await request(`${baseUrl}/${platform}/scan/login/result`, { signal: pollAbortController.signal });
        if (activePlatform === platform && generation === loginGeneration) renderProgress(progress);
    } catch (error) {
        if (error.name === 'AbortError' || generation !== loginGeneration) return;
        stopPolling();
        loginFeedback.textContent = error.message;
        loginFeedback.classList.toggle('login-feedback-error', true);
    } finally {
        polling = false;
        pollAbortController = null;
    }
}

async function refreshScanImage() {
    if (activePlatform) await startLogin(activePlatform, activeScanMethod, loginMode);
}

/** 核验指定平台已保存的登录态，显示结果并刷新列表，不自动发起登录。 */
async function checkLogin(platform, button) {
    if (checkingPlatforms.has(platform)) return;
    // 检测期间按钮置灰并提示，结束后由列表重绘恢复
    checkingPlatforms.add(platform);
    button.disabled = true;
    button.textContent = '检测中…';
    try {
        const result = await request(`${baseUrl}/${platform}/check`, { method: 'POST' });
        showNotice(`${result.platformName}：${statusText(result.status)}`);
    } catch (error) {
        showNotice(error.message);
    } finally {
        checkingPlatforms.delete(platform);
        await loadPlatforms();
    }
}

/** 仅检测已登录平台；操作结束恢复按钮，结果仍以服务端核验为准。 */
async function checkLoggedInPlatforms() {
    const button = document.getElementById('check-logged-in-platforms');
    button.disabled = true;
    button.classList.add('is-loading');
    try {
        const checked = await request(baseUrl + '/logged-in/check', { method: 'POST' });
        await loadPlatforms();
        showNotice(checked.length
            ? `已检测 ${checked.length} 个已登录平台：${checked.map(platform => `${platform.platformName} ${statusText(platform.status)}`).join('、')}`
            : '没有需要检测的已登录平台。');
    } catch (error) {
        showNotice(error.message);
    } finally {
        button.disabled = false;
        button.classList.remove('is-loading');
    }
}

/** 先关闭本页登录窗口和读取，再请求服务端清理本次登录；已有登录态保留。 */
async function cancelLogin() {
    if (!activePlatform || cancelPending) return;
    const platform = activePlatform;
    cancelPending = true;
    setLoginBusy(true);
    ++loginGeneration;
    stopPolling();
    // 页面立即退出；服务端浏览器核验可能仍在执行，取消请求在后台等待清理。
    activePlatform = null;
    loginTask.close();
    scanPreview.hidden = true;
    document.getElementById('douyin-verification').hidden = true;
    loginScreenshot.removeAttribute('src');
    showNotice('正在关闭本次登录…');
    try {
        await request(`${baseUrl}/${platform}/login/cancel`, { method: 'POST' });
        showNotice('已取消本次登录；数据库中已有登录态未删除。');
    } catch (error) {
        showNotice(`窗口已关闭，但服务端登录任务取消失败：${error.message}`);
    } finally {
        cancelPending = false;
        setLoginBusy(false);
    }
}

document.getElementById('check-logged-in-platforms').addEventListener('click', checkLoggedInPlatforms);
document.getElementById('status-filter').addEventListener('change', filterPlatformRows);
document.getElementById('douyin-receive-sms').addEventListener('click', () =>
    submitLoginAction('identity-verification/RECEIVE_SMS', {}));
document.getElementById('douyin-send-sms').addEventListener('click', () =>
    submitLoginAction('identity-verification/SEND_SMS', {}));
document.getElementById('douyin-verification-code-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const code = document.getElementById('douyin-verification-code');
    await submitLoginAction('identity-verification/sms-code', { code: code.value });
    code.value = '';
});
for (const button of document.querySelectorAll('[data-login-mode]')) {
    button.addEventListener('click', () => switchLoginMode(button.dataset.loginMode));
}
for (const button of document.querySelectorAll('[data-scan-method]')) {
    button.addEventListener('click', () => {
        if (activePlatform && button.dataset.scanMethod !== activeScanMethod) {
            startLogin(activePlatform, button.dataset.scanMethod, 'qr');
        }
    });
}
document.getElementById('send-sms-code').addEventListener('click', async () => {
    const phone = document.getElementById('sms-phone');
    if (!phone.reportValidity()) return;
    await submitLoginAction('sms-code', { phone: phone.value });
});
document.getElementById('sms-login-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const code = document.getElementById('sms-code');
    await submitLoginAction('sms', { code: code.value });
    code.value = '';
});
document.getElementById('password-login-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const account = document.getElementById('login-account');
    const password = document.getElementById('login-password');
    await submitLoginAction('password', { account: account.value, password: password.value });
    password.value = '';
});
document.getElementById('refresh-login').addEventListener('click', refreshScanImage);
document.getElementById('cancel-login').addEventListener('click', cancelLogin);
document.getElementById('login-close').addEventListener('click', cancelLogin);
loginTask.addEventListener('cancel', (event) => { event.preventDefault(); cancelLogin(); });
window.addEventListener('beforeunload', stopPolling);
loadPlatforms();
