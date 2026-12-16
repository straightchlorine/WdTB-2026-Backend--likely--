package pl.wsb.likely;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A full application context for a service test, with a clock the test can move.
 *
 * <p>Every test class that uses it must add its own {@code @TestPropertySource} with a unique
 * {@code spring.datasource.url=jdbc:h2:mem:<name>;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1}, so
 * committed rows stay in a database no other test reads.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
            "spring.jpa.show-sql=false",
            "spring.h2.console.enabled=false",
            "spring.main.banner-mode=off",
            "logging.level.root=WARN"
        })
@Import(TestClockConfig.class)
public @interface ServiceTest {}
