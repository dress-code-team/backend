package team.dresscode.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@OpenAPIDefinition(info = @Info(title = "드레스코드 API", version = "${api.docs.revision:working-tree}"))
public class DressCodeApplication {
    public static void main(String[] args) {
        SpringApplication.run(DressCodeApplication.class, args);
    }
}
