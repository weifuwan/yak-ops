package io.yak.ops.metadata;

public final class MetadataObjects {

    private MetadataObjects() {
    }

    public static boolean sameAddress(MetadataObject left, MetadataObject right) {
        return left.type() == right.type() && left.identifier().equals(right.identifier());
    }
}
