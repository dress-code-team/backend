// 기본 동작(S3)의 viewer request. 확장자 없는 화면 경로는 index.html을 준다.
// 배포 전체의 오류 페이지 설정을 쓰면 API의 403·404까지 HTML로 바뀌므로 함수로 처리한다.
function handler(event) {
    var request = event.request;
    var name = request.uri.substring(request.uri.lastIndexOf('/') + 1);
    if (name.indexOf('.') === -1) {
        request.uri = '/index.html';
    }
    return request;
}
