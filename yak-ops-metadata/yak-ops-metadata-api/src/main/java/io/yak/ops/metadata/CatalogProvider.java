package io.yak.ops.metadata;

/** Matches an access provider by short name. One descriptor serves many registrations. */
public interface CatalogProvider {

    String shortName();

    Catalog catalog();
}
