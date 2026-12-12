package team.dresscode.domain.shop.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SampleShopController {
    @GetMapping("/test/shop-controller")
    public String shop() {
        return "shop";
    }
}
