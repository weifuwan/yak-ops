package io.yak.ops.dataservice.api.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ParameterDoc {

    private String name;

    private String type;

    private Boolean required;

    private String defaultValue;

    private String operator;

    private String location;

    private String description;

    private String example;

    public ParameterDoc(String name, String type, Boolean required, String description, String example) {
        this(name, type, required, null, "EQ", "QUERY", description, example);
    }

    public ParameterDoc(String name, String type, Boolean required, String defaultValue,
                        String operator, String location, String description, String example) {
        this.name = name;
        this.type = type;
        this.required = required;
        this.defaultValue = defaultValue;
        this.operator = operator;
        this.location = location;
        this.description = description;
        this.example = example;
    }
}
