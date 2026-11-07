package com.warehouse.model;

import java.io.Serializable;

public class ArchivedBatch extends Batch implements Serializable {
    private static final long serialVersionUID = 1L;

    public ArchivedBatch(int article, String name, int quantity, int cell, String arrivalDate) {
        super(article, name, quantity, cell, arrivalDate);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ArchivedBatch other)) return false;
        return super.equals(other);
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }
}