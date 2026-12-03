import assert from "node:assert/strict";
import { afterEach, test } from "node:test";

import { copyTextToClipboard } from "../apps/web/utils/clipboard.ts";

const originalNavigator = Object.getOwnPropertyDescriptor(globalThis, "navigator");
const originalDocument = Object.getOwnPropertyDescriptor(globalThis, "document");

function restoreGlobals() {
  if (originalNavigator) Object.defineProperty(globalThis, "navigator", originalNavigator);
  else delete globalThis.navigator;

  if (originalDocument) Object.defineProperty(globalThis, "document", originalDocument);
  else delete globalThis.document;
}

afterEach(restoreGlobals);

function installBrowser({ clipboard, legacyCopyResult = true } = {}) {
  let appendedTextarea;
  let copiedCommand;

  const document = {
    activeElement: { focus() {} },
    body: {
      appendChild(element) {
        appendedTextarea = element;
        element.isConnected = true;
      },
    },
    createElement(tag) {
      assert.equal(tag, "textarea");
      return {
        value: "",
        style: {},
        isConnected: false,
        setAttribute() {},
        focus() {},
        select() {},
        setSelectionRange(start, end) {
          this.selection = [start, end];
        },
        remove() {
          this.isConnected = false;
        },
      };
    },
    execCommand(command) {
      copiedCommand = command;
      return legacyCopyResult;
    },
  };

  Object.defineProperty(globalThis, "navigator", {
    configurable: true,
    value: clipboard ? { clipboard } : {},
  });
  Object.defineProperty(globalThis, "document", {
    configurable: true,
    value: document,
  });

  return {
    get appendedTextarea() {
      return appendedTextarea;
    },
    get copiedCommand() {
      return copiedCommand;
    },
  };
}

test("uses the modern Clipboard API when it succeeds", async () => {
  let copied;
  const browser = installBrowser({
    clipboard: {
      async writeText(value) {
        copied = value;
      },
    },
  });

  await copyTextToClipboard("secret-token");

  assert.equal(copied, "secret-token");
  assert.equal(browser.copiedCommand, undefined);
  assert.equal(browser.appendedTextarea, undefined);
});

test("uses the synchronous fallback when Clipboard API is unavailable", async () => {
  const browser = installBrowser();
  const copyPromise = copyTextToClipboard("task-id-123");

  // The legacy command must run before the user-activation event handler returns.
  assert.equal(browser.copiedCommand, "copy");
  await copyPromise;

  assert.equal(browser.appendedTextarea.value, "task-id-123");
  assert.equal(browser.appendedTextarea.isConnected, false);
});

test("falls back when the modern Clipboard API rejects", async () => {
  const browser = installBrowser({
    clipboard: {
      async writeText() {
        throw new Error("permission denied");
      },
    },
  });

  await copyTextToClipboard("DDL");

  assert.equal(browser.appendedTextarea.value, "DDL");
  assert.equal(browser.copiedCommand, "copy");
});

test("rejects when both clipboard mechanisms fail", async () => {
  installBrowser({ legacyCopyResult: false });

  await assert.rejects(
    copyTextToClipboard("cannot-copy"),
    /Clipboard access is unavailable/,
  );
});

test("rejects safely when the document is unavailable", async () => {
  Object.defineProperty(globalThis, "navigator", {
    configurable: true,
    value: {},
  });
  delete globalThis.document;

  await assert.rejects(
    copyTextToClipboard("server-side"),
    /Clipboard access is unavailable/,
  );
});
