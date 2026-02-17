package org.misoenergy.gridassistant.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DemoController {

    @GetMapping("/demo")
    public String demoPage() {
        return "forward:/demo.html";
    }
}
