package com.bontu.evms.auth.config;

import com.bontu.evms.auth.user.UserService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Creates the first ADMIN from environment variables, because registration never can. */
@Component
public class AdminInitializer implements ApplicationRunner {

    private final UserService userService;
    private final String email;
    private final String password;

    public AdminInitializer(UserService userService,
                            @Value("${app.admin.email:}") String email,
                            @Value("${app.admin.password:}") String password) {
        this.userService = userService;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!email.isBlank() && !password.isBlank()) {
            userService.createAdminIfMissing(email, password);
        }
    }
}
