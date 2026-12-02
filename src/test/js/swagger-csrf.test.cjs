const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const source = fs.readFileSync(path.join(__dirname, "../../main/resources/swagger-ui/csrf-request-interceptor.js"), "utf8");
const location = new URL("https://hobanwooradar.duckdns.org/swagger-ui/index.html");

function interceptor(fetch, page = location) {
    return vm.runInNewContext("(" + source + ")", { URL, window: { location: page }, fetch });
}

function csrfResponse(token = "session-token") {
    return { ok: true, status: 200, json: async () => ({ headerName: "X-CSRF-TOKEN", token }) };
}

for (const method of ["GET", "HEAD", "OPTIONS", "TRACE"]) {
    test(method + " does not fetch a CSRF token", async () => {
        const handle = interceptor(() => assert.fail("Safe requests must not fetch CSRF"));
        const request = { url: "/csrf", method };
        assert.equal(await handle(request), request);
        assert.equal(request.headers, undefined);
    });
}

for (const method of ["POST", "PUT", "PATCH", "DELETE"]) {
    test(method + " fetches and attaches the current session token", async () => {
        let calls = 0;
        const handle = interceptor(async (url, options) => {
            calls++;
            assert.equal(url.href, "https://hobanwooradar.duckdns.org/csrf");
            assert.equal(options.credentials, "same-origin");
            assert.equal(options.cache, "no-store");
            assert.equal(options.redirect, "error");
            return csrfResponse("token-" + calls);
        });
        const request = { url: "/api/posts", method: method.toLowerCase(), headers: { "x-csrf-token": "stale", Accept: "application/json" } };
        assert.equal(await handle(request), request);
        assert.equal(request.credentials, "same-origin");
        assert.equal(request.headers["X-CSRF-TOKEN"], "token-1");
        assert.equal(request.headers["x-csrf-token"], undefined);
        assert.equal(request.headers.Accept, "application/json");
        await handle(request);
        assert.equal(request.headers["X-CSRF-TOKEN"], "token-2");
    });
}

test("tokens are not fetched or leaked to a different origin", async () => {
    const handle = interceptor(() => assert.fail("Must not fetch a token for another origin"));
    for (const url of ["https://example.com/api/posts", "http://hobanwooradar.duckdns.org/api/posts"]) {
        await assert.rejects(handle({ url, method: "POST" }), /현재 서버/);
    }
});

test("context path is preserved when fetching CSRF", async () => {
    const handle = interceptor(async (url) => {
        assert.equal(url.pathname, "/backend/csrf");
        return csrfResponse();
    }, new URL("https://hobanwooradar.duckdns.org/backend/swagger-ui/index.html"));
    const result = await handle({ url: "/backend/api/posts", method: "POST" });
    assert.equal(result.headers["X-CSRF-TOKEN"], "session-token");
});

test("expired login stops the request with an actionable error", async () => {
    const handle = interceptor(async () => ({ ok: false, status: 401 }));
    await assert.rejects(handle({ url: "/api/posts", method: "POST" }), /로그인이 필요/);
});

test("server and network failures do not send the mutation", async () => {
    const failed = interceptor(async () => ({ ok: false, status: 503 }));
    await assert.rejects(failed({ url: "/api/posts", method: "POST" }), /503/);
    const offline = interceptor(async () => { throw new Error("offline"); });
    await assert.rejects(offline({ url: "/api/posts", method: "POST" }), /offline/);
});

test("invalid token responses are rejected", async () => {
    for (const body of [{}, { headerName: "Authorization", token: "invalid" }, { headerName: "X-CSRF-TOKEN", token: "" }]) {
        const handle = interceptor(async () => ({ ok: true, status: 200, json: async () => body }));
        await assert.rejects(handle({ url: "/api/posts", method: "POST" }), /올바른 CSRF/);
    }
});
