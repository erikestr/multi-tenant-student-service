package dev.erikestr.security.home;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/")
public class HomePage {

    @GetMapping()
    public String getHomePage() {
        return "Welcome to the Home Page!";
    }
}
