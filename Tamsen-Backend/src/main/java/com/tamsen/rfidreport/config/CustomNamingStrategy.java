package com.tamsen.rfidreport.config;

import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl;
import org.hibernate.engine.jdbc.env.spi.JdbcEnvironment;

import java.util.Set;

public class CustomNamingStrategy extends PhysicalNamingStrategyStandardImpl {

    private static final Set<String> PRESERVE_AS_IS = Set.of(
            "NameMapping","Activeunits_table"
    );

    @Override
    public Identifier toPhysicalTableName(
            Identifier logicalName,
            JdbcEnvironment context
    ) {

        if (logicalName != null &&
                PRESERVE_AS_IS.contains(logicalName.getText())) {

            return Identifier.toIdentifier(
                    logicalName.getText(),
                    true
            );
        }

        // remaining tables normal lowercase
        String tableName = logicalName.getText()
                .replaceAll("([a-z])([A-Z])", "$1_$2")
                .toLowerCase();
        System.out.println(tableName);
        return Identifier.toIdentifier(tableName);
    }

    @Override
    public Identifier toPhysicalColumnName(
            Identifier logicalName,
            JdbcEnvironment context
    ) {

        String columnName = logicalName.getText()
                .replaceAll("([a-z])([A-Z])", "$1_$2")
                .toLowerCase();

        return Identifier.toIdentifier(columnName);
    }
}