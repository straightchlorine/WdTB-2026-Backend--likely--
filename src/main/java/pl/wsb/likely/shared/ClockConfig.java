package pl.wsb.likely.shared;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClockConfig {

    // Tests replace it with a fixed clock.
    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }
}
