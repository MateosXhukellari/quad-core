package al.hackathon.onboarding;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OnboardingCopilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(OnboardingCopilotApplication.class, args);
    }
}
