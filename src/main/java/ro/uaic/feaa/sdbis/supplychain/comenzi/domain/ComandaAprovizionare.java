package ro.uaic.feaa.sdbis.supplychain.comenzi.domain;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.ComandaAnulataEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.ComandaConfirmataEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.ComandaExpediataEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.ComandaInchisaEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.ComandaReceptionataEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.ComandaRefuzataEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.LotCarantinatEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.LotRespinsEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.event.LotReturnatEvent;
import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.IdLot;
import ro.uaic.feaa.sdbis.supplychain.shared.annotation.AggregateRoot;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonManagedReference;

/**
 * Aggregate Root for the Procurement Order Management Bounded Context.
 * Garanteaza invarianții din Tabelul 2.1 (Lifecycle Guard, Lot Quantity Boundary, Cascading Cancellation, Quality Feedback).
 */
@AggregateRoot
@Entity
@Table(name = "comenzi_aprovizionare")
public class ComandaAprovizionare implements Serializable {
    private static final long serialVersionUID = 1L;


    // --- 1. Fields ---
    @EmbeddedId
    private IdComanda id;

    @NotBlank
    @Column(nullable = false, unique = true)
    private String numarComanda;

    @NotNull
    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "furnizor_id"))
    private IdFurnizor furnizorId;

    @NotNull
    @Column(nullable = false)
    private UUID cumparatorId;

    @NotNull
    @Column(nullable = false)
    private LocalDate dataComanda;

    @NotNull
    @Column(nullable = false)
    private LocalDate dataLivrareCeruta;

    private LocalDate dataLivrarePromisa;

    @NotBlank
    @Column(nullable = false)
    private String depozit;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StareComanda stareComanda;

    @Column(name = "data_aprobare")
    private Instant dataAprobare;

    @Column(name = "aprobat_de")
    private UUID aprobatDe;

    @Column(name = "nivel_aprobare")
    private String nivelAprobare;

    @Column(name = "data_inchidere")
    private Instant dataInchidere;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    @Version
    @Column(name = "version")
    private Long version = 0L;

    @NotEmpty
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "comenzi_linii", joinColumns = @JoinColumn(name = "comanda_id"))
    @OrderColumn(name = "linie_idx")
    @SuppressWarnings("serial") // Collection interface List does not implement Serializable directly; runtime instance is ArrayList
    private List<LinieComanda> linii = new ArrayList<>();

    @JsonManagedReference("comanda-loturi")
    @OneToMany(mappedBy = "comanda", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderColumn(name = "lot_idx")
    @SuppressWarnings("serial") // Collection interface List does not implement Serializable directly; runtime instance is ArrayList
    private List<Lot> loturi = new ArrayList<>();

    @JsonManagedReference("comanda-expedieri")
    @OneToMany(mappedBy = "comanda", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderColumn(name = "expediere_idx")
    @SuppressWarnings("serial") // Collection interface List does not implement Serializable directly; runtime instance is ArrayList
    private List<Expediere> expedieri = new ArrayList<>();

    @Embedded
    @AttributeOverride(name = "dataEstimata", column = @Column(name = "estimare_data"))
    @AttributeOverride(name = "metoda", column = @Column(name = "estimare_metoda"))
    private EstimareLivrare estimare;

    // --- 2. Lifecycle Callbacks ---
    @PrePersist
    protected void onPrePersist() {
        if (createdAt == null) createdAt = Instant.now();
        updatedAt = Instant.now();
    }

    @PreUpdate
    protected void onPreUpdate() {
        updatedAt = Instant.now();
    }

    // --- 3. Constructors ---
    protected ComandaAprovizionare() {}

    public ComandaAprovizionare(IdComanda id, String numarComanda, IdFurnizor furnizorId, UUID cumparatorId,
                               LocalDate dataComanda, LocalDate dataLivrareCeruta, String depozit,
                               List<LinieComanda> linii) {
        this.id = Objects.requireNonNull(id, "id cannot be null");
        this.numarComanda = Objects.requireNonNull(numarComanda, "numarComanda cannot be null");
        this.furnizorId = Objects.requireNonNull(furnizorId, "furnizorId cannot be null");
        this.cumparatorId = Objects.requireNonNull(cumparatorId, "cumparatorId cannot be null");
        this.dataComanda = Objects.requireNonNull(dataComanda, "dataComanda cannot be null");
        this.dataLivrareCeruta = Objects.requireNonNull(dataLivrareCeruta, "dataLivrareCeruta cannot be null");
        this.depozit = Objects.requireNonNull(depozit, "depozit cannot be null");
        if (linii == null || linii.isEmpty()) {
            throw new IllegalArgumentException("Comanda must have at least one line");
        }
        this.linii.addAll(linii);
        this.stareComanda = StareComanda.Solicitat;
    }

    // --- 4. Domain Operations & Lifecycle Transitions ---
    public void trimiteLaFurnizor() {
        validaStarePermiteOperatia(StareComanda.Solicitat);
    }

    public void actualizeazaDetalii(LocalDate dataLivrareCeruta, String depozit) {
        validaStarePermiteOperatia(StareComanda.Solicitat);
        if (dataLivrareCeruta != null) {
            if (dataLivrareCeruta.isBefore(this.dataComanda)) {
                throw new IllegalArgumentException("Data livrare ceruta cannot be before data comanda");
            }
            this.dataLivrareCeruta = dataLivrareCeruta;
        }
        if (depozit != null && !depozit.trim().isEmpty()) {
            this.depozit = depozit.trim();
        }
    }

    public void aproba(UUID utilizatorId, String nivel) {
        validaStarePermiteOperatia(StareComanda.Solicitat);
        this.stareComanda = StareComanda.Aprobat;
        this.aprobatDe = utilizatorId;
        this.dataAprobare = Instant.now();
        this.nivelAprobare = nivel;
    }

    public void returneazaLaDraft() {
        validaStarePermiteOperatia(StareComanda.Aprobat);
        this.stareComanda = StareComanda.Solicitat;
        this.aprobatDe = null;
        this.dataAprobare = null;
        this.nivelAprobare = null;
    }

    public ComandaConfirmataEvent confirma(LocalDate dataPromisa) {
        validaStarePermiteOperatia(StareComanda.Aprobat);
        this.dataLivrarePromisa = Objects.requireNonNull(dataPromisa, "dataLivrarePromisa cannot be null");
        this.stareComanda = StareComanda.Confirmat;
        return new ComandaConfirmataEvent(UUID.randomUUID(), Instant.now(), this.id, dataPromisa);
    }

    public ComandaRefuzataEvent refuza() {
        validaStarePermiteOperatia(StareComanda.Solicitat, StareComanda.Aprobat);
        this.stareComanda = StareComanda.Refuzat;
        return new ComandaRefuzataEvent(UUID.randomUUID(), Instant.now(), this.id);
    }

    public IdLot planificaLot(String codLot, CodMaterial material, Cantitate cantitate, LocalDate productie, LocalDate expirare) {
        validaStarePermiteOperatia(StareComanda.Confirmat, StareComanda.InTranzit, StareComanda.ReceptionatPartial);
        validaCantitateLot(material, cantitate);
        IdLot newId = IdLot.random();
        Lot lot = new Lot(newId, codLot, material, cantitate, productie, expirare);
        lot.ataseazaComanda(this);
        this.loturi.add(lot);
        return newId;
    }

    public ComandaExpediataEvent inregistreazaExpediere(String transportator, String awb, Set<IdLot> loturiExpediate) {
        validaStarePermiteOperatia(StareComanda.Confirmat, StareComanda.InTranzit, StareComanda.ReceptionatPartial);
        for (IdLot lotId : loturiExpediate) {
            Lot lot = gasesteLot(lotId);
            lot.expediaza();
        }
        Expediere exp = new Expediere(this, transportator, awb, LocalDate.now(), loturiExpediate);
        this.expedieri.add(exp);
        this.stareComanda = StareComanda.InTranzit;
        return new ComandaExpediataEvent(UUID.randomUUID(), Instant.now(), this.id, transportator, awb, loturiExpediate);
    }

    public ComandaReceptionataEvent inregistreazaReceptie(IdLot lotId, Cantitate primit) {
        validaStarePermiteOperatia(StareComanda.InTranzit, StareComanda.ReceptionatPartial);
        Lot lot = gasesteLot(lotId);
        lot.receptioneaza(primit);

        boolean acoperita = esteAcoperitaIntegral();
        if (acoperita) {
            this.stareComanda = StareComanda.Receptionat;
        } else {
            this.stareComanda = StareComanda.ReceptionatPartial;
        }

        return new ComandaReceptionataEvent(
            UUID.randomUUID(),
            Instant.now(),
            this.id,
            this.furnizorId,
            lotId,
            lot.getMaterial(),
            primit.getValoare(),
            primit.getUnitateMasura(),
            acoperita
        );
    }

    public LotCarantinatEvent plaseazaLotInCarantina(IdLot lotId) {
        Lot lot = gasesteLot(lotId);
        lot.plaseazaInCarantina();
        sincronizeazaStareCalitate();
        return new LotCarantinatEvent(UUID.randomUUID(), Instant.now(), this.id, lotId);
    }

    public LotRespinsEvent aplicaVerdictInspectie(IdLot lotId, RezultatCalitateLot rezultat) {
        Lot lot = gasesteLot(lotId);
        if (rezultat == RezultatCalitateLot.Conform || rezultat == RezultatCalitateLot.Scutit) {
            lot.elibereazaInStoc();
            sincronizeazaStareCalitate();
            return null;
        } else {
            lot.respinge();
            sincronizeazaStareCalitate();
            return new LotRespinsEvent(UUID.randomUUID(), Instant.now(), this.id, lotId, "Neconformitate calitate inspectie AQL");
        }
    }

    public LotReturnatEvent returneazaLotFurnizorului(IdLot lotId) {
        Lot lot = gasesteLot(lotId);
        lot.returneazaFurnizorului();
        sincronizeazaStareCalitate();
        return new LotReturnatEvent(UUID.randomUUID(), Instant.now(), this.id, lotId);
    }

    public ComandaInchisaEvent inchideComanda() {
        validaStarePermiteOperatia(StareComanda.Receptionat, StareComanda.ReceptionatPartial);
        this.stareComanda = StareComanda.Inchis;
        this.dataInchidere = Instant.now();
        return new ComandaInchisaEvent(UUID.randomUUID(), Instant.now(), this.id);
    }

    public ComandaAnulataEvent anuleazaComanda() {
        if (this.stareComanda == StareComanda.Receptionat
                || this.stareComanda == StareComanda.Inchis
                || this.stareComanda == StareComanda.Anulat) {
            throw new IllegalStateException("Cannot cancel an order in terminal state: " + stareComanda);
        }

        List<IdLot> loturiAnulate = new ArrayList<>();
        for (Lot lot : this.loturi) {
            if (lot.esteInainteDeReception()) {
                lot.anuleaza();
                loturiAnulate.add(lot.getIdLot());
            }
        }
        this.stareComanda = StareComanda.Anulat;

        return new ComandaAnulataEvent(
            UUID.randomUUID(),
            Instant.now(),
            this.id,
            loturiAnulate
        );
    }

    public Cantitate calculeazaCantitatePrimita(CodMaterial material) {
        Cantitate total = null;
        for (Lot lot : loturi) {
            if (lot.getMaterial().equals(material)
                    && lot.getStareLot() != StareLot.Respins
                    && lot.getStareLot() != StareLot.Returnat
                    && lot.getStareLot() != StareLot.Anulat) {
                if (total == null) {
                    total = lot.getCantitatePrimita();
                } else {
                    total = total.adauga(lot.getCantitatePrimita());
                }
            }
        }
        if (total == null) {
            for (LinieComanda l : linii) {
                if (l.getMaterial().equals(material)) {
                    return Cantitate.zero(l.getCantitate().getUnitateMasura());
                }
            }
            return Cantitate.zero("BUC");
        }
        return total;
    }

    public Cantitate calculeazaCantitateRamasa(CodMaterial material) {
        LinieComanda linie = linii.stream()
            .filter(l -> l.getMaterial().equals(material))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Material not found on order: " + material));
        Cantitate primita = calculeazaCantitatePrimita(material);
        BigDecimal ramasa = linie.getCantitate().getValoare().subtract(primita.getValoare());
        if (ramasa.compareTo(BigDecimal.ZERO) < 0) ramasa = BigDecimal.ZERO;
        return new Cantitate(ramasa, linie.getCantitate().getUnitateMasura());
    }

    public boolean esteAcoperitaIntegral() {
        for (LinieComanda linie : linii) {
            Cantitate primita = calculeazaCantitatePrimita(linie.getMaterial());
            if (!primita.acopera(linie.getCantitate())) {
                return false;
            }
        }
        return true;
    }

    public BigDecimal calculeazaTotal() {
        BigDecimal total = BigDecimal.ZERO;
        if (linii != null) {
            for (LinieComanda l : linii) {
                total = total.add(l.valoareLinie());
            }
        }
        return total;
    }

    public MetriciLivrareVO extrageMetrici() {
        CodMaterial primMaterial = linii.get(0).getMaterial();
        return new MetriciLivrareVO(furnizorId, primMaterial, dataComanda, dataLivrarePromisa);
    }

    public void inregistreazaEstimare(EstimareLivrare e) {
        this.estimare = Objects.requireNonNull(e, "EstimareLivrare cannot be null");
    }

    // --- 5. Private Invariant Guards & Helpers ---
    private void validaStarePermiteOperatia(StareComanda... permise) {
        for (StareComanda p : permise) {
            if (this.stareComanda == p) return;
        }
        throw new IllegalStateException("Operation not allowed in current state: " + stareComanda);
    }

    private void validaCantitateLot(CodMaterial material, Cantitate nouaCantitate) {
        LinieComanda linie = linii.stream()
            .filter(l -> l.getMaterial().equals(material))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Material not on order: " + material));

        BigDecimal planificatTotal = BigDecimal.ZERO;
        for (Lot lot : loturi) {
            if (lot.getMaterial().equals(material)
                    && lot.getStareLot() != StareLot.Anulat
                    && lot.getStareLot() != StareLot.Respins
                    && lot.getStareLot() != StareLot.Returnat) {
                planificatTotal = planificatTotal.add(lot.getCantitate().getValoare());
            }
        }
        BigDecimal dupaAdaugare = planificatTotal.add(nouaCantitate.getValoare());
        if (dupaAdaugare.compareTo(linie.getCantitate().getValoare()) > 0) {
            throw new IllegalArgumentException("Sum of lot quantities (" + dupaAdaugare + ") exceeds ordered quantity (" + linie.getCantitate().getValoare() + ")");
        }
    }

    private Lot gasesteLot(IdLot lotId) {
        return loturi.stream()
            .filter(l -> l.getIdLot().equals(lotId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Lot not found on this order: " + lotId));
    }

    private void sincronizeazaStareCalitate() {
        if (this.stareComanda == StareComanda.Receptionat && !esteAcoperitaIntegral()) {
            this.stareComanda = StareComanda.ReceptionatPartial;
        }
    }

    // --- 6. Getters ---
    public IdComanda getId() { return id; }
    public String getNumarComanda() { return numarComanda; }
    public IdFurnizor getFurnizorId() { return furnizorId; }
    public UUID getCumparatorId() { return cumparatorId; }
    public LocalDate getDataComanda() { return dataComanda; }
    public LocalDate getDataLivrareCeruta() { return dataLivrareCeruta; }
    public LocalDate getDataLivrarePromisa() { return dataLivrarePromisa; }
    public String getDepozit() { return depozit; }
    public StareComanda getStareComanda() { return stareComanda; }
    public Instant getDataAprobare() { return dataAprobare; }
    public UUID getAprobatDe() { return aprobatDe; }
    public String getNivelAprobare() { return nivelAprobare; }
    public Instant getDataInchidere() { return dataInchidere; }
    public List<LinieComanda> getLinii() { return Collections.unmodifiableList(linii); }
    public List<Lot> getLoturi() { return Collections.unmodifiableList(loturi); }
    public List<Expediere> getExpedieri() { return Collections.unmodifiableList(expedieri); }
    public EstimareLivrare getEstimare() { return estimare; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }

    // --- 7. Identity & Presentation ---
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ComandaAprovizionare that)) return false;
        return Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "ComandaAprovizionare[id=" + id + ", nr=" + numarComanda + ", stare=" + stareComanda + "]";
    }
}
