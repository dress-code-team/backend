package team.dresscode.common.response;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 공통 에러 응답을 확인하기 위한 테스트 전용 컨트롤러. */
@RestController
class FailingTestController {
    record Body(String value) {
    }

    @GetMapping("/test/errors/unexpected")
    String unexpected() {
        throw new IllegalStateException("테스트용 예외");
    }

    @PostMapping("/test/errors/json-only")
    String jsonOnly(@RequestBody Body body) {
        return body.value();
    }
}
