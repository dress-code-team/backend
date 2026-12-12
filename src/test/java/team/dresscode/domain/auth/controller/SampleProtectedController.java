package team.dresscode.domain.auth.controller;

import java.security.Principal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SampleProtectedController {
    @GetMapping("/test/protected")
    public String userId(Principal principal) {
        return principal.getName();
    }
}
