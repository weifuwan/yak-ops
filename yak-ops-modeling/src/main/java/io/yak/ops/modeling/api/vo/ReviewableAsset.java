package io.yak.ops.modeling.api.vo;

/** Common fields for a workspace model or indicator in a page of search results. */
public interface ReviewableAsset {

    String getId();

    Boolean getSubmit();

    void setReviewState(String reviewState);

    void setDirector(String director);
}
