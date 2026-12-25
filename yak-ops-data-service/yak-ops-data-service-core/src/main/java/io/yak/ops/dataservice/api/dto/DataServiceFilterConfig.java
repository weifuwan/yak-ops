package io.yak.ops.dataservice.api.dto;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceFilterConfig {

    private List<RequestFilterRule> request = new ArrayList<>();

    private ResponseFilter response = new ResponseFilter();

    @Data
    public static class RequestFilterRule {

        private String target;

        private String engine;

        private String expression;
    }

    @Data
    public static class ResponseFilter {

        private List<String> includeFields = new ArrayList<>();

        private List<String> excludeFields = new ArrayList<>();

        private List<MaskRule> masks = new ArrayList<>();
    }

    @Data
    public static class MaskRule {

        private String field;

        private Long policyId;

        private String type;

        private String pattern;

        private String replacement;
    }
}
