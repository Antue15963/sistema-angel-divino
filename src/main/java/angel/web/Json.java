package angel.web;

import angel.domain.Domain;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.module.SimpleModule;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

final class Json {
    private static final DateTimeFormatter HTTP_DATE =
            DateTimeFormatter.ofPattern("EEE, dd MMM uuuu HH:mm:ss 'GMT'", Locale.US);
    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {};
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .registerModule(new SimpleModule()
                    .addSerializer(BigDecimal.class, new JsonSerializer<>() {
                        @Override
                        public void serialize(BigDecimal value, JsonGenerator out, SerializerProvider provider) throws IOException {
                            out.writeString(value.toPlainString());
                        }
                    })
                    .addSerializer(LocalDateTime.class, new JsonSerializer<>() {
                        @Override
                        public void serialize(LocalDateTime value, JsonGenerator out, SerializerProvider provider) throws IOException {
                            out.writeString(HTTP_DATE.format(value.atOffset(ZoneOffset.UTC)));
                        }
                    }));

    static byte[] write(Object value) {
        try {
            return MAPPER.writeValueAsBytes(value);
        } catch (IOException error) {
            throw new IllegalArgumentException("No se pudo generar el documento JSON.", error);
        }
    }

    static Map<String, Object> object(byte[] body, String errorMessage) {
        try {
            Map<String, Object> value = MAPPER.readValue(body, OBJECT);
            if (value != null) {
                return value;
            }
        } catch (IOException ignored) {
        }
        throw new Domain.Problem(400, errorMessage);
    }
}
