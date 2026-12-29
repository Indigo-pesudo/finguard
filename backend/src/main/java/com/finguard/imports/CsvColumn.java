package com.finguard.imports;

/** A file may leave out columns that are not required. */
public record CsvColumn(String name, boolean required) {
}
