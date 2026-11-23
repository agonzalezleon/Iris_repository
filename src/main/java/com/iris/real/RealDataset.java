package com.iris.real;

import com.iris.model.AppOperation;
import com.iris.model.OperationRelation;

import java.util.*;

public record RealDataset(
        List<AppOperation> operations,
        Map<String, List<AppOperation>> byDe11,
        List<OperationRelation> relations,
        String summary
) {

    public RealDataset {

        operations =
                List.copyOf(operations);

        byDe11 =
                Map.copyOf(byDe11);

        relations =
                List.copyOf(relations);
    }
}