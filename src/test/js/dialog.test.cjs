const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

/** 用原生事件验证公共关闭约定；窗口渲染和焦点交由浏览器回归。 */
function createDialogs() {
    class Dialog extends EventTarget {
        open = true;
        getBoundingClientRect() { return {left:10, right:100, top:10, bottom:100}; }
        closest() { return this; }
        close() { this.open = false; this.dispatchEvent(new Event("close")); }
    }
    const locked = new Map(), closed = [], parent = new Dialog(), child = new Dialog();
    let allowed = true;
    const context = vm.createContext({window:{}, document:{body:{classList:{toggle(name, value) { locked.set(name, value); }}}}});
    vm.runInContext(fs.readFileSync(path.join(__dirname, "../../main/resources/static/admin/shared/dialog.js"), "utf8"), context);
    context.window.AdminDialogs.bind([parent, child], {canClose:() => allowed, onClose:dialog => closed.push(dialog)});
    return {parent, child, closed, locked, allow(value) { allowed = value; }};
}

test("业务禁止关闭时阻止 ESC；允许关闭时保留原生行为", () => {
    const dialogs = createDialogs();
    dialogs.allow(false);
    const blocked = new Event("cancel", {cancelable:true});
    dialogs.child.dispatchEvent(blocked);
    assert.equal(blocked.defaultPrevented, true);
    dialogs.allow(true);
    const allowed = new Event("cancel", {cancelable:true});
    dialogs.child.dispatchEvent(allowed);
    assert.equal(allowed.defaultPrevented, false);
});

/** 按键事件：target 由派发时设为窗口本身，替身的 closest 返回自己。 */
function escape(isComposing = false) {
    return Object.assign(new Event("keydown", {cancelable:true}), {key:"Escape", isComposing});
}

test("ESC 由按键接管：业务不允许时每次都拦下，允许时关闭", () => {
    const dialogs = createDialogs();
    dialogs.allow(false);
    for (let i = 0; i < 3; i++) {
        const blocked = escape();
        dialogs.child.dispatchEvent(blocked);
        assert.equal(blocked.defaultPrevented, true);
        assert.equal(dialogs.child.open, true);
    }
    dialogs.allow(true);
    dialogs.child.dispatchEvent(escape());
    assert.equal(dialogs.child.open, false);
});

test("输入法选字中的 ESC 和其他按键不处理", () => {
    const dialogs = createDialogs();
    const composing = escape(true);
    dialogs.child.dispatchEvent(composing);
    assert.equal(composing.defaultPrevented, false);
    assert.equal(dialogs.child.open, true);
    const enter = Object.assign(new Event("keydown", {cancelable:true}), {key:"Enter"});
    dialogs.child.dispatchEvent(enter);
    assert.equal(enter.defaultPrevented, false);
    assert.equal(dialogs.child.open, true);
});

test("只有点击遮罩且业务允许时关闭，不把窗口内点击当成关闭", () => {
    const dialogs = createDialogs();
    dialogs.child.dispatchEvent(Object.assign(new Event("click"), {clientX:20, clientY:20}));
    assert.equal(dialogs.child.open, true);
    dialogs.allow(false);
    dialogs.child.dispatchEvent(Object.assign(new Event("click"), {clientX:0, clientY:0}));
    assert.equal(dialogs.child.open, true);
    dialogs.allow(true);
    dialogs.child.dispatchEvent(Object.assign(new Event("click"), {clientX:0, clientY:0}));
    assert.equal(dialogs.child.open, false);
    assert.equal(dialogs.closed[0], dialogs.child);
});

test("子窗口关闭仍保留滚动锁，最后一个窗口关闭后解除", () => {
    const dialogs = createDialogs();
    dialogs.child.close();
    assert.equal(dialogs.locked.get("task-dialog-open"), true);
    dialogs.parent.close();
    assert.equal(dialogs.locked.get("task-dialog-open"), false);
});

test("迟到的 close 事件不清理已重新打开的窗口", () => {
    const dialogs = createDialogs();
    dialogs.child.dispatchEvent(new Event("close"));
    assert.equal(dialogs.closed.length, 0);
});

/** 表单弹窗的未保存确认：用普通对象当表单字段，window.confirm 换成记录调用的替身。 */
function createGuard() {
    const asked = [], name = {name:"name", type:"text", value:""}, enabled = {name:"enabled", type:"checkbox", checked:false};
    const unnamed = {name:"", type:"button", value:"不参与比较"};
    let answer = false, saving = false;
    const context = vm.createContext({window:{confirm:message => { asked.push(message); return answer; }}, document:{}});
    vm.runInContext(fs.readFileSync(path.join(__dirname, "../../main/resources/static/admin/shared/dialog.js"), "utf8"), context);
    const guard = context.window.AdminDialogs.guardForm({elements:[name, unnamed, enabled]}, () => saving);
    guard.remember();
    return {guard, asked, name, enabled, unnamed, answer(value) { answer = value; }, saving(value) { saving = value; }};
}

test("表单没改过直接关，改过先确认，确认放弃才关", () => {
    const form = createGuard();
    assert.equal(form.guard.canClose(), true);
    assert.equal(form.asked.length, 0);
    form.unnamed.value = "没有 name 的按钮文字变化不算改动";
    assert.equal(form.guard.canClose(), true);
    form.name.value = "新项目";
    assert.equal(form.guard.canClose(), false);
    form.answer(true);
    assert.equal(form.guard.canClose(), true);
    assert.equal(form.asked.length, 2);
});

test("勾选框的改动也算；remember 之后以新内容为准", () => {
    const form = createGuard();
    form.enabled.checked = true;
    assert.equal(form.guard.canClose(), false);
    form.guard.remember();
    assert.equal(form.guard.canClose(), true);
});

test("保存中一律不关，也不弹确认", () => {
    const form = createGuard();
    form.saving(true);
    assert.equal(form.guard.canClose(), false);
    form.name.value = "保存中的改动";
    assert.equal(form.guard.canClose(), false);
    assert.equal(form.asked.length, 0);
});
