const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs"), path = require("node:path"), vm = require("node:vm");

/** 加载实际展示函数，只提供最小 DOM；不替换链接校验或草稿地址规则。 */
function createView() {
    const context = vm.createContext({window:{}, URL, document:{createElement:tag => ({tag})}});
    for (const file of ["shared/format.js", "publishing/status.js", "url-utils.js"]) {
        vm.runInContext(fs.readFileSync(path.join(__dirname, "../../main/resources/static/admin", file), "utf8"), context);
    }
    return context;
}

test("时间统一显示为年-月-日 时:分:秒，缺失及非法日期不显示1970或Invalid Date", () => {
    const view = createView(), format = view.window.AdminFormat.dateTime;
    for (const value of [null, undefined, "", "invalid-date"]) assert.equal(format(value), "—");
    // 接口返回的不带时区的时间按本地时间理解，数字与原文一致；个位数补零，微秒不显示
    assert.equal(format("2026-01-05T08:03:09"), "2026-01-05 08:03:09");
    assert.equal(format("2026-12-01T19:43:00.123456"), "2026-12-01 19:43:00");
    // 带时区的时间换算到浏览器本地时区
    const zoned = "2026-10-17T11:30:00+08:00", local = new Date(zoned);
    const pad = number => String(number).padStart(2, "0");
    assert.equal(format(zoned), local.getFullYear() + "-" + pad(local.getMonth() + 1) + "-" + pad(local.getDate())
        + " " + pad(local.getHours()) + ":" + pad(local.getMinutes()) + ":" + pad(local.getSeconds()));
    // 导出网页的导出时间直接传 Date
    assert.equal(format(new Date(2026, 0, 5, 8, 3, 9)), "2026-01-05 08:03:09");
});

test("发布文案字典只负责展示，所有原有状态保留且不可变", () => {
    const labels = createView().window.PublishStatus.labels;
    assert.equal(Object.keys(labels).length, 8);
    assert.equal(labels.PRE_PUBLISH_FAILED, "预发布失败");
    assert.equal(labels.PUBLISHED, "实际发布成功");
    assert.equal(Object.isFrozen(labels), true);
});

test("网页链接保留安全属性与纯文本标题，非网页地址不插入", () => {
    const links = createView().window.UrlUtils, children = [], container = {append:node => children.push(node)};
    const link = links.appendWebLink(container, "https://example.invalid/a", "<script>只作文本</script>");
    assert.equal(link.href, "https://example.invalid/a");
    assert.equal(link.textContent, "<script>只作文本</script>");
    assert.equal(link.target, "_blank"); assert.equal(link.rel, "noopener noreferrer");
    for (const url of ["javascript:alert(1)", "data:text/html,test", "file:///test", "invalid"]) {
        assert.equal(links.appendWebLink(container, url, "无效"), null);
    }
    assert.equal(children.length, 1);
});

test("公众号入口、已有深链和补充草稿ID的规则不变", () => {
    const links = createView().window.UrlUtils, children = [], container = {append:node => children.push(node)};
    links.appendDraftEntry(container, {platformType:"WECHAT_OFFICIAL_ACCOUNT", remoteContentId:"test-draft"});
    assert.match(children[0].href, /^https:\/\/mp\.weixin\.qq\.com\/cgi-bin\/appmsg\?/);
    assert.match(children[0].title, /自行选择草稿/);
    // 草稿链接已含草稿 ID（有草稿深链的平台）时原样使用
    const deep = "https://example.invalid/editor?article_id=123";
    links.appendDraftEntry(container, {platformType:"BAIJIAHAO", draftUrl:deep, remoteContentId:"123"});
    assert.equal(children[1].href, deep);
    // 不含时以 hash 参数 id 补上
    links.appendDraftEntry(container, {platformType:"EASTMONEY", draftUrl:"https://example.invalid/index.html#/", remoteContentId:"123"});
    assert.equal(new URL(children[2].href).hash, "#/?id=123");
});

test("链接工具只经 UrlUtils 提供，不再留下全局函数", () => {
    const view = createView();
    assert.deepEqual(Object.keys(view.window.UrlUtils).sort(), ["appendDraftEntry", "appendWebLink"]);
    for (const name of ["safeWebUrl", "draftEntry", "appendDraftEntry", "appendWebLink", "withDraftId", "appendHashParam"]) {
        assert.equal(typeof view[name], "undefined", name);
    }
});
