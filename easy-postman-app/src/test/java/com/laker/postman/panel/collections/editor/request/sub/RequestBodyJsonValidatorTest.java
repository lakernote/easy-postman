package com.laker.postman.panel.collections.editor.request.sub;

import com.laker.postman.util.MessageKeys;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;

public class RequestBodyJsonValidatorTest {
    @Test
    public void jsonTemplatesShouldKeepSyntaxChecksOutsideVariableFragments() {
        String body = """
                {
                  /* The variable delimiter is {{ */
                  "count": 1{{prefix}}{{suffix}}.{{fraction}},
                  "payload": {{payload}}
                }""";
        assertNull(RequestBodyJsonValidator.validate(body));

        var notice = RequestBodyJsonValidator.validate(body.replace(",", ""));
        assertNotNull(notice);
        assertEquals(notice.messageKey(), MessageKeys.REQUEST_BODY_JSON_MISSING_COMMA);
        assertEquals(notice.offset(), body.indexOf("\"payload\"") - 1);
        assertNotNull(RequestBodyJsonValidator.validate("{\"value\": '{{payload}}'}"));
    }

    @Test
    public void numericTemplatesShouldReportImpossibleLiteralCharacters() {
        String body = "{\"value\":1+{{$randomInt}}}";
        var notice = RequestBodyJsonValidator.validate(body);
        assertNotNull(notice);
        assertEquals(notice.messageKey(), MessageKeys.REQUEST_BODY_JSON_INVALID_NUMBER);
        assertEquals(notice.offset(), body.indexOf('+'));

        assertNull(RequestBodyJsonValidator.validate("{\"value\":0{{decimalOrExponent}}}"));
        assertNull(RequestBodyJsonValidator.validate("{\"value\":1e+{{exponent}}}"));
        assertNull(RequestBodyJsonValidator.validate("{\"value\":1e{{exponent}}}"));
    }

    @Test
    public void variableAfterLiteralShouldNotSwallowLiteralCharacters() {
        String body = "{\"flag\": true{{suffix}}}";
        var notice = RequestBodyJsonValidator.validate(body);
        assertNotNull(notice);
        assertEquals(notice.messageKey(), MessageKeys.REQUEST_BODY_JSON_MISSING_COMMA);
        assertEquals(notice.offset(), body.indexOf("{{"));
    }

    @Test
    public void nestingLimitShouldHaveNoSourceLocation() {
        var notice = RequestBodyJsonValidator.validate("[".repeat(1500) + "0" + "]".repeat(1500));
        assertNotNull(notice);
        assertEquals(notice.messageKey(), MessageKeys.REQUEST_BODY_JSON_VALIDATION_LIMIT);
        assertEquals(notice.offset(), -1);
    }
}
