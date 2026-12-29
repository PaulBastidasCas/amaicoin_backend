package ec.amaicoin.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.JsonNode;

/**
 * La descripción de la API en {@code /v3/api-docs}, de la que la PWA genera sus tipos, y su página para probarla,
 * {@code /swagger-ui.html}. Sale de los controladores, así que siempre está al día. Solo en desarrollo.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
public class OpenApiConfig {

    private static final String JWT = "jwt";
    private static final String PROBLEMA = "Problem";
    private static final List<String> SIN_JWT = List.of("/api/public/", "/api/auth/", "/api/guest/");

    /** Va antes que la cadena de la API, que niega toda ruta que no conoce y cuya CSP no deja cargar una página. */
    @Bean
    @Order(1)
    SecurityFilterChain documentacion(HttpSecurity http) throws Exception {
        return http.securityMatcher("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml", "/swagger-ui.html", "/swagger-ui/**")
                .authorizeHttpRequests(rutas -> rutas.anyRequest().permitAll()).build();
    }

    @Bean
    OpenAPI descripcion() {
        SpringDocUtils.getConfig().replaceWithSchema(JsonNode.class, new ObjectSchema());
        return new OpenAPI()
                .info(new Info().title("API de AmaiCoin").version("1")
                        .description("Todo error llega como application/problem+json, con un campo code para el programa y"
                                + " detail para mostrar."))
                .components(new Components().addSecuritySchemes(JWT,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(JWT));
    }

    /** A cada operación le agrega el error, y a las que no piden sesión les quita el candado. */
    @Bean
    OpenApiCustomizer erroresYSesion() {
        return api -> {
            api.getComponents().addSchemas(PROBLEMA, problema());       // antes no: springdoc borra lo que nadie usa
            api.getPaths().forEach((ruta, operaciones) -> operaciones.readOperations().forEach(operacion -> {
                operacion.getResponses().addApiResponse("default", new ApiResponse().description("Error")
                        .content(new Content().addMediaType("application/problem+json",
                                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEMA)))));
                if (SIN_JWT.stream().anyMatch(ruta::startsWith)) {
                    operacion.setSecurity(List.of());
                }
            }));
        };
    }

    private static Schema<?> problema() {
        Schema<?> campo = new ObjectSchema().addProperty("field", new StringSchema())
                .addProperty("message", new StringSchema());
        Schema<?> problema = new ObjectSchema()
                .addProperty("status", new IntegerSchema())
                .addProperty("code", new StringSchema())
                .addProperty("detail", new StringSchema())
                .addProperty("errors", new ArraySchema().items(campo).description("Solo si algún dato está mal"))
                .addProperty("errorId", new StringSchema().description("Solo con INTERNAL_ERROR"))
                .required(List.of("status", "code", "detail"));
        SpringDocUtils.handleSchemaTypes(campo);        // OpenAPI 3.1 lee los tipos de otro campo
        SpringDocUtils.handleSchemaTypes(problema);
        return problema;
    }
}
