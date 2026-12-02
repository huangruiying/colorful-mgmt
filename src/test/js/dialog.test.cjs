const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

/**
 * 用原生事件验证公共关闭约定；窗口渲染、焦点和站内确认框交由浏览器回归（.test/confirm-dialog-check.js）。
 * 关闭判断可能要等确认框（返回 Promise），所以关闭发生在微任务之后，断言前先 settle()。
 */
function createDialogs() {
    class Dialog extends EventTarget {
        open = true;
        getBoundingClientRect() { return {left:10, right:100, top:10, bottom:100}; }
        closest() { return this; }
        close() { this.open = false; this.dispatchEvent(new Event("close")); }
    }
    const locked = new Map(), closed = [], parent = new Dialog(), child = new Dialog();
    let decide = () => true, asked = 0;
    const context = vm.createContext({window:{}, document:{body:{classList:{toggle(name, value) { locked.set(name, value); }}}}});
    vm.runInContext(fs.readFileSync(path.join(__dirname, "../../main/resources/static/admin/shared/dialog.js"), "utf8"), context);
    context.window.AdminDialogs.bind([parent, child], {canClose:() => { asked++; return decide(); }, onClose:dialog => closed.push(dialog)});
    return {parent, child, closed, locked, asked:() => asked, decide(fn) { decide = fn; }};
}

/** 等关闭判断（含 Promise）走完 */
const settle = () => new Promise(resolve => setTimeout(resolve, 0));

/** @return {Event} 一次 ESC 按键；target 由派发时设为窗口本身，替身的 closest 返回自己 */
function escape(isComposing = false) {
    return Object.assign(new Event("keydown", {cancelable:true}), {key:"Escape", isComposing});
}

test("ESC 由按键接管：总是拦下浏览器的默认关闭，业务不允许时连按也不关，允许时关闭", async () => {
    const dialogs = createDialogs();
    dialogs.decide(() => false);
    for (let i = 0; i < 3; i++) {
        const blocked = escape();
        dialogs.child.dispatchEvent(blocked);
        assert.equal(blocked.defaultPrevented, true);
        await settle();
        assert.equal(dialogs.child.open, true);
    }
    dialogs.decide(() => true);
    dialogs.child.dispatchEvent(escape());
    await settle();
    assert.equal(dialogs.child.open, false);
});

test("关闭判断可以等确认框：等结果期间重复按 ESC 只问一次，确认后才关", async () => {
    const dialogs = createDialogs();
    let answer;
    dialogs.decide(() => new Promise(resolve => { answer = resolve; }));
    dialogs.child.dispatchEvent(escape());
    dialogs.child.dispatchEvent(escape());
    dialogs.child.dispatchEvent(Object.assign(new Event("click"), {clientX:0, clientY:0}));
    await settle();
    assert.equal(dialogs.asked(), 1);
    assert.equal(dialogs.child.open, true);
    answer(true);
    await settle();
    assert.equal(dialogs.child.open, false);
});

test("焦点不在窗口里时浏览器的取消事件也先拦下，再按判断结果关闭", async () => {
    const dialogs = createDialogs();
    dialogs.decide(() => false);
    const blocked = new Event("cancel", {cancelable:true});
    dialogs.child.dispatchEvent(blocked);
    assert.equal(blocked.defaultPrevented, true);
    await settle();
    assert.equal(dialogs.child.open, true);
    dialogs.decide(() => true);
    dialogs.child.dispatchEvent(new Event("cancel", {cancelable:true}));
    await settle();
    assert.equal(dialogs.child.open, false);
});

test("输入法选字中的 ESC 和其他按键不处理", async () => {
    const dialogs = createDialogs();
    const composing = escape(true);
    dialogs.child.dispatchEvent(composing);
    assert.equal(composing.defaultPrevented, false);
    const enter = Object.assign(new Event("keydown", {cancelable:true}), {key:"Enter"});
    dialogs.child.dispatchEvent(enter);
    assert.equal(enter.defaultPrevented, false);
    await settle();
    assert.equal(dialogs.child.open, true);
    assert.equal(dialogs.asked(), 0);
});

test("只有点击遮罩且业务允许时关闭，不把窗口内点击当成关闭", async () => {
    const dialogs = createDialogs();
    dialogs.child.dispatchEvent(Object.assign(new Event("click"), {clientX:20, clientY:20}));
    await settle();
    assert.equal(dialogs.child.open, true);
    assert.equal(dialogs.asked(), 0);
    dialogs.decide(() => false);
    dialogs.child.dispatchEvent(Object.assign(new Event("click"), {clientX:0, clientY:0}));
    await settle();
    assert.equal(dialogs.child.open, true);
    dialogs.decide(() => true);
    dialogs.child.dispatchEvent(Object.assign(new Event("click"), {clientX:0, clientY:0}));
    await settle();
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

/** 表单弹窗的未保存确认：用普通对象当表单字段，询问是否放弃换成记录调用的替身（真实确认框在浏览器回归里测）。 */
function createGuard() {
    const name = {name:"name", type:"text", value:""}, enabled = {name:"enabled", type:"checkbox", checked:false};
    const unnamed = {name:"", type:"button", value:"不参与比较"};
    let answer = false, saving = false, asked = 0;
    const context = vm.createContext({window:{}, document:{}});
    vm.runInContext(fs.readFileSync(path.join(__dirname, "../../main/resources/static/admin/shared/dialog.js"), "utf8"), context);
    const guard = context.window.AdminDialogs.guardForm({elements:[name, unnamed, enabled]}, () => saving,
        async () => { asked++; return answer; });
    guard.remember();
    return {guard, name, enabled, unnamed, asked:() => asked, answer(value) { answer = value; }, saving(value) { saving = value; }};
}

test("表单没改过直接关，改过先确认，确认放弃才关", async () => {
    const form = createGuard();
    assert.equal(await form.guard.canClose(), true);
    assert.equal(form.asked(), 0);
    form.unnamed.value = "没有 name 的按钮文字变化不算改动";
    assert.equal(await form.guard.canClose(), true);
    form.name.value = "新项目";
    assert.equal(await form.guard.canClose(), false);
    form.answer(true);
    assert.equal(await form.guard.canClose(), true);
    assert.equal(form.asked(), 2);
});

test("勾选框的改动也算；remember 之后以新内容为准", async () => {
    const form = createGuard();
    form.enabled.checked = true;
    assert.equal(await form.guard.canClose(), false);
    form.guard.remember();
    assert.equal(await form.guard.canClose(), true);
});

test("保存中一律不关，也不弹确认", async () => {
    const form = createGuard();
    form.saving(true);
    assert.equal(await form.guard.canClose(), false);
    form.name.value = "保存中的改动";
    assert.equal(await form.guard.canClose(), false);
    assert.equal(form.asked(), 0);
});
