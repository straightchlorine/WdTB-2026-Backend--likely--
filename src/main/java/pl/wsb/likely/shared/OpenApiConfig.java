package pl.wsb.likely.shared;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String SCHEME = "userId";

    @Bean
    OpenAPI likelyOpenApi() {
        SecurityScheme userId =
                new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("X-User-Id")
                        .description("Id of an account from GET /api/users. A stand-in for login.");

        return new OpenAPI()
                .info(
                        new Info()
                                .title("Likely API")
                                .version("1.0")
                                .description(
                                        "Forecasting tournament on virtual points. Prices come"
                                                + " from an LMSR market maker."))
                .components(new Components().addSecuritySchemes(SCHEME, userId))
                .addSecurityItem(new SecurityRequirement().addList(SCHEME));
    }
}
