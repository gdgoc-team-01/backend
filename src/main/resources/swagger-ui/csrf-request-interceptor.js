async function (request) {
    const target = new URL(request.url, window.location.href);
    const method = (request.method || "GET").toUpperCase();
    if (["GET", "HEAD", "OPTIONS", "TRACE"].includes(method)) {
        return request;
    }
    if (target.origin !== window.location.origin) {
        throw new Error("CSRF 토큰은 현재 서버로 보내는 요청에만 사용할 수 있습니다.");
    }

    request.credentials = "same-origin";
    const response = await fetch(new URL("../csrf", window.location.href), {
        credentials: "same-origin",
        cache: "no-store",
        redirect: "error",
        headers: { Accept: "application/json" }
    });
    if (response.status === 401) {
        throw new Error("로그인이 필요합니다. 같은 브라우저에서 서버의 Google 로그인을 완료한 뒤 다시 실행하세요.");
    }
    if (!response.ok) {
        throw new Error("CSRF 토큰 발급에 실패했습니다. 상태 코드: " + response.status);
    }

    const { headerName, token } = await response.json();
    if (headerName !== "X-CSRF-TOKEN" || typeof token !== "string" || token.length === 0) {
        throw new Error("올바른 CSRF 토큰을 받지 못했습니다.");
    }
    request.headers = request.headers || {};
    for (const name of Object.keys(request.headers)) {
        if (name.toLowerCase() === headerName.toLowerCase()) {
            delete request.headers[name];
        }
    }
    request.headers[headerName] = token;
    return request;
}
