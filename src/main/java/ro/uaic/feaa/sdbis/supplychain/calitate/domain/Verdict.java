package ro.uaic.feaa.sdbis.supplychain.calitate.domain;

import ro.uaic.feaa.sdbis.supplychain.shared.annotation.ValueObject;

@ValueObject
public enum Verdict {
    Conforma,
    Neconforma,
    Acceptat,
    Respins,
    InReanaliza,
    Admis,
    Conditionat,
    InAsteptare;

    public boolean esteConforma() {
        return this == Conforma || this == Acceptat || this == Admis;
    }

    public boolean esteNeconforma() {
        return this == Neconforma || this == Respins;
    }
}
