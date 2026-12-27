package com.finguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps docs/openapi.json equal to the real API. The frontend generates its types from that file.
 * After changing the API, run: mvnw test -Dtest=ApiDescriptionTest -Dopenapi.update=true
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, ApiDescriptionTest.Description.class})
class ApiDescriptionTest {

    private static final Path FILE = Path.of("..", "docs", "openapi.json");

    @Autowired
    MockMvc mvc;

    @Test
    void theSavedDescriptionMatchesTheApi() throws Exception {
        var response = mvc.perform(get("/v3/api-docs").with(user("anyone"))).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        // Sorted, so the file is the same on every computer.
        var mapper = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT, SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
        var content = mapper.readValue(response.getContentAsString(StandardCharsets.UTF_8), Map.class);
        var actual = mapper.writeValueAsString(content).replace("\r\n", "\n") + "\n";

        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(FILE, actual);
        }
        assertThat(Files.readString(FILE).replace("\r\n", "\n"))
                .as("docs/openapi.json is out of date. See the comment on this test.").isEqualTo(actual);
    }

    @TestConfiguration
    static class Description {

        @Bean
        OpenApiCustomizer withoutUnstableParts() {
            return api -> {
                api.setServers(null);
                // Numbered in an order that can differ between computers. Nothing uses them.
                api.getPaths().values().forEach(path -> path.readOperations().forEach(o -> o.setOperationId(null)));
            };
        }

        /** Our JSON always contains every field of a record. Those marked @Nullable can be null. */
        @Bean
        ModelConverter recordFields() {
            return (type, context, chain) -> {
                if (!chain.hasNext()) {
                    return null;
                }
                var schema = chain.next().resolve(type, context, chain);
                var record = recordClass(type);
                if (record != null && schema != null && schema.get$ref() != null) {
                    var name = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);
                    describe(record, context.getDefinedModels().get(name));
                }
                return schema;
            };
        }

        private static Class<?> recordClass(AnnotatedType type) {
            JavaType javaType = Json.mapper().constructType(type.getType());
            return javaType != null && javaType.isRecordType() ? javaType.getRawClass() : null;
        }

        private static void describe(Class<?> record, Schema<?> model) {
            var components = List.of(record.getRecordComponents());
            model.setRequired(components.stream().map(RecordComponent::getName).toList());
            for (var component : components) {
                if (component.getAnnotatedType().isAnnotationPresent(Nullable.class)) {
                    var property = model.getProperties().get(component.getName());
                    if (property.get$ref() != null) {
                        // A link to another record cannot have a type of its own.
                        model.getProperties().put(component.getName(), new JsonSchema()
                                .oneOf(List.of(property, new JsonSchema().types(Set.of("null")))));
                    } else if (property.getOneOf() == null) {
                        assertThat(property.getTypes()).as("type of %s", component).isNotNull();
                        property.addType("null");
                    }
                }
            }
        }
    }
}
