import assert from "node:assert/strict";
import { afterEach, test } from "node:test";

import { createUuid } from "../apps/web/utils/uuid.ts";

const originalCrypto = Object.getOwnPropertyDescriptor(globalThis, "crypto");

function restoreCrypto() {
  if (originalCrypto) Object.defineProperty(globalThis, "crypto", originalCrypto);
  else delete globalThis.crypto;
}

afterEach(restoreCrypto);

test("uses crypto.randomUUID when the secure-context API is available", () => {
  Object.defineProperty(globalThis, "crypto", {
    configurable: true,
    value: {
      randomUUID: () => "native-random-uuid",
    },
  });

  assert.equal(createUuid(), "native-random-uuid");
});

test("creates an RFC 4122 v4 UUID with getRandomValues when randomUUID is unavailable", () => {
  Object.defineProperty(globalThis, "crypto", {
    configurable: true,
    value: {
      getRandomValues(bytes) {
        bytes.set(Array.from({ length: 16 }, (_, index) => index));
        return bytes;
      },
    },
  });

  assert.equal(createUuid(), "00010203-0405-4607-8809-0a0b0c0d0e0f");
});

test("fails with a clear error when no secure random API is available", () => {
  Object.defineProperty(globalThis, "crypto", {
    configurable: true,
    value: {},
  });

  assert.throws(
    () => createUuid(),
    /Secure random number generation is unavailable/,
  );
});
