// /api/* 동작의 viewer request. 백엔드 경로에는 /api가 없다(Vite 개발 프록시와 같은 규칙).
function handler(event) {
    var request = event.request;
    request.uri = request.uri.replace(/^\/api(?=\/|$)/, '') || '/';
    return request;
}
