package ro.uaic.feaa.sdbis.supplychain.infrastructure.metadata;

import org.springframework.stereotype.Service;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Calificativ;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareFurnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareInspectie;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareNCR;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Verdict;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.RezultatCalitateLot;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareComanda;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareLot;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareFactura;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareNIR;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareOrdinPlata;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Single Source of Truth for ERP domain status semantics, workflow guidance,
 * allowed transitions, and immutability rules. Derived directly from Java domain enums.
 */
@Service
public class MetadataDictionaryService {

    public record StatusDefinition(
            String code,
            String label,
            String category,
            String severity,
            String description,
            String nextAction,
            boolean immutable,
            List<String> allowedTransitions
    ) {
        public StatusDefinition(
                String code,
                String label,
                String category,
                String severity,
                String description,
                String nextAction,
                boolean immutable
        ) {
            this(code, label, category, severity, description, nextAction, immutable, List.of());
        }
    }

    public record PipelineTransition(
            String from,
            String to,
            String action,
            String kind
    ) {}

    public record PipelineDefinition(
            String id,
            String name,
            String domain,
            String route,
            String filterParam,
            String summary,
            List<String> happyPath,
            List<String> exceptionStates,
            List<PipelineTransition> transitions
    ) {}

    public record GovernanceRule(
            String id,
            String title,
            String category,
            String value,
            String description
    ) {}

    public record DictionaryResponse(
            String version,
            int totalStatuses,
            Map<String, StatusDefinition> statuses,
            List<PipelineDefinition> pipelines,
            List<GovernanceRule> governanceRules
    ) {}

    private final DictionaryResponse cachedDictionary;

    public MetadataDictionaryService() {
        Map<String, StatusDefinition> map = new LinkedHashMap<>();

        // 1. Purchase Orders (StareComanda)
        for (StareComanda s : StareComanda.values()) {
            map.put(s.name(), switch (s) {
                case Solicitat -> new StatusDefinition(
                        s.name(), "Requested", "Purchase Order", "warning",
                        "Draft purchase requisition awaiting management approval before being transmitted to the vendor.",
                        "Review warehouse destination and delivery date (editable while Requested), then Approve or Reject.",
                        false
                );
                case Aprobat -> new StatusDefinition(
                        s.name(), "Approved", "Purchase Order", "success",
                        "Budget and procurement terms have been authorized by management.",
                        "Awaiting vendor confirmation, or Return to Draft for revision before dispatch.",
                        false,
                        List.of("Confirmat", "Solicitat", "Refuzat", "Anulat")
                );
                case Confirmat -> new StatusDefinition(
                        s.name(), "Confirmed", "Purchase Order", "info",
                        "The approved vendor has acknowledged the purchase order and committed to the delivery schedule.",
                        "Monitor inbound shipment milestones until goods enter transit.",
                        true
                );
                case Refuzat -> new StatusDefinition(
                        s.name(), "Rejected", "Purchase Order", "destructive",
                        "The purchase order was declined during approval or rejected by the vendor.",
                        "No further procurement actions allowed. Issue a new purchase order if demand remains.",
                        true
                );
                case InTranzit -> new StatusDefinition(
                        s.name(), "In Transit", "Purchase Order", "info",
                        "Vendor has dispatched the shipment; goods are currently moving toward the target warehouse.",
                        "Prepare warehouse dock receiving and AQL quality inspection upon arrival.",
                        true
                );
                case ReceptionatPartial -> new StatusDefinition(
                        s.name(), "Partially Received", "Purchase Order", "info",
                        "One or more lots have arrived at the warehouse, but remaining ordered quantities are still open.",
                        "Record remaining goods receipts (NIR) or execute Close Short if remaining balance will not ship.",
                        false,
                        List.of("Receptionat", "InTranzit", "Inchis", "Anulat")
                );
                case Receptionat -> new StatusDefinition(
                        s.name(), "Received", "Purchase Order", "info",
                        "All ordered quantities have been physically received at the destination warehouse.",
                        "Proceed with 3-Way Match (PO vs. NIR vs. Supplier Invoice) to authorize financial settlement.",
                        true
                );
                case Inchis -> new StatusDefinition(
                        s.name(), "Closed", "Purchase Order", "secondary",
                        "The procurement lifecycle is fully completed, reconciled, and archived for audit.",
                        "Terminal audit state. No further modifications permitted.",
                        true
                );
                case Anulat -> new StatusDefinition(
                        s.name(), "Cancelled", "Purchase Order", "destructive",
                        "The purchase order was voided prior to completion.",
                        "Terminal state retained for compliance audit trails.",
                        true
                );
            });
        }

        // 2. Supplier Invoices (StareFactura)
        for (StareFactura s : StareFactura.values()) {
            map.put(s.name(), switch (s) {
                case Inregistrata -> new StatusDefinition(
                        s.name(), "Registered", "Supplier Invoice", "warning",
                        "Supplier invoice has been logged in Accounts Payable and awaits 3-Way Match verification.",
                        "Run 3-Way Match against the Purchase Order and Goods Receipt (NIR) to clear for payment.",
                        false
                );
                case InVerificare -> new StatusDefinition(
                        s.name(), "In Verification", "Supplier Invoice", "info",
                        "Invoice line items and tax totals are actively being verified against warehouse receipts.",
                        "Resolve any quantity or unit-price variances exceeding the ±2% tolerance.",
                        false
                );
                case Blocata -> new StatusDefinition(
                        s.name(), "Blocked", "Supplier Invoice", "destructive",
                        "Payment is blocked due to a 3-Way Match discrepancy (quantity/price variance beyond tolerance).",
                        "Re-run 3-Way Match, open a vendor dispute, or apply audited Variance Override (Finance/Admin).",
                        false,
                        List.of("InVerificare", "AprobataLaPlata", "Contestata", "Anulata")
                );
                case Contestata -> new StatusDefinition(
                        s.name(), "Disputed", "Supplier Invoice", "destructive",
                        "Invoice has been formally disputed with the vendor due to billing or delivery discrepancies.",
                        "Use Resolve Dispute to resume 3-Way Match verification once vendor clarifies, or cancel invoice.",
                        false,
                        List.of("InVerificare", "Anulata")
                );
                case AprobataLaPlata -> new StatusDefinition(
                        s.name(), "Approved for Payment", "Supplier Invoice", "success",
                        "Invoice passed 3-Way Match and is cleared for treasury disbursement.",
                        "Create a Payment Order to initiate Four-Eyes approval and Stripe/bank settlement.",
                        true
                );
                case PartialPlatita -> new StatusDefinition(
                        s.name(), "Partially Paid", "Supplier Invoice", "info",
                        "A partial settlement has been executed; an open balance still remains payable.",
                        "Create an additional Payment Order for the remaining open balance.",
                        false
                );
                case Platita -> new StatusDefinition(
                        s.name(), "Paid", "Supplier Invoice", "success",
                        "Invoice balance has been settled in full and matched to an executed payment.",
                        "Immutable financial record. Retained for statutory accounting and audit.",
                        true
                );
                case Anulata -> new StatusDefinition(
                        s.name(), "Cancelled", "Supplier Invoice", "destructive",
                        "Supplier invoice has been voided and excluded from Accounts Payable.",
                        "Terminal state. No payments can be issued against this document.",
                        true
                );
            });
        }

        // 3. Goods Receipts / NIR (StareNIR)
        for (StareNIR s : StareNIR.values()) {
            map.put(s.name(), switch (s) {
                case Generat -> new StatusDefinition(
                        s.name(), "Generated", "Goods Receipt (NIR)", "warning",
                        "Goods Receipt note was created upon warehouse arrival and awaits reconciliation.",
                        "Match against the corresponding supplier invoice or reverse (Stornare) if recorded in error.",
                        false
                );
                case InReconciliere -> new StatusDefinition(
                        s.name(), "Reconciling", "Goods Receipt (NIR)", "info",
                        "Received lot quantities are being cross-checked against PO commitments and invoice lines.",
                        "Complete 3-Way Match to move this NIR to Reconciled.",
                        false
                );
                case CuDiscrepante -> new StatusDefinition(
                        s.name(), "With Discrepancies", "Goods Receipt (NIR)", "destructive",
                        "Received quantities or quality verdicts deviate from the Purchase Order specification.",
                        "Review linked NCR-8D or reverse (Stornare) if warehouse count was incorrect.",
                        false
                );
                case Reconciliat -> new StatusDefinition(
                        s.name(), "Reconciled", "Goods Receipt (NIR)", "success",
                        "Warehouse receipt quantities and values have been validated against PO and invoice.",
                        "Ready to Post to Accounting (Contabilizare) to lock inventory valuation in the General Ledger.",
                        false
                );
                case Contabilizat -> new StatusDefinition(
                        s.name(), "Posted to GL", "Goods Receipt (NIR)", "success",
                        "Inventory valuation has been officially posted to the General Ledger.",
                        "Immutable accounting document. Direct edits are prohibited by accounting standards.",
                        true
                );
                case Stornat -> new StatusDefinition(
                        s.name(), "Reversed", "Goods Receipt (NIR)", "destructive",
                        "Goods Receipt has been formally reversed with an audit reason and removed from active stock.",
                        "Terminal state. Issue a new NIR if replacement goods are received.",
                        true
                );
            });
        }

        // 4. Payment Orders (StareOrdinPlata)
        for (StareOrdinPlata s : StareOrdinPlata.values()) {
            map.put(s.name(), switch (s) {
                case Creat -> new StatusDefinition(
                        s.name(), "Created", "Payment Order", "warning",
                        "Payment instruction has been drafted against an approved invoice.",
                        "Requires Four-Eyes approval by an authorized finance approver before bank/Stripe execution.",
                        false
                );
                case InAprobare -> new StatusDefinition(
                        s.name(), "Pending Approval", "Payment Order", "warning",
                        "Payment order is queued for secondary authorization under Four-Eyes treasury controls.",
                        "Approve the Payment Order to unlock Stripe Checkout or bank transmission.",
                        false
                );
                case Aprobat -> new StatusDefinition(
                        s.name(), "Approved", "Payment Order", "success",
                        "Payment order passed Four-Eyes approval and is authorized for immediate settlement.",
                        "Execute payment via Stripe Checkout or mark bank transmission.",
                        false
                );
                case TransmisLaBanca -> new StatusDefinition(
                        s.name(), "Sent to Bank", "Payment Order", "info",
                        "Payment instruction has been dispatched to the banking rail or Stripe clearing gateway.",
                        "Awaiting final settlement confirmation webhook or bank statement reconciliation.",
                        true
                );
                case Executat -> new StatusDefinition(
                        s.name(), "Executed", "Payment Order", "success",
                        "Funds settlement has been confirmed by Stripe/bank and applied to the supplier invoice.",
                        "Immutable treasury record. Linked invoice balance is updated automatically.",
                        true
                );
                case RespinsDeBanca -> new StatusDefinition(
                        s.name(), "Bank Rejected", "Payment Order", "destructive",
                        "Settlement was declined by the card issuer, Stripe gateway, or bank (e.g., insufficient funds or 3DS failure).",
                        "Use Pay / Fix to retry settlement with a valid payment method.",
                        false
                );
                case Anulat -> new StatusDefinition(
                        s.name(), "Cancelled", "Payment Order", "destructive",
                        "Payment order was cancelled before funds were disbursed.",
                        "Terminal state. Create a new Payment Order if the invoice still carries an open balance.",
                        true
                );
            });
        }

        // 5. Non-Conformance Reports / NCR-8D (StareNCR)
        for (StareNCR s : StareNCR.values()) {
            map.put(s.name(), switch (s) {
                case Deschis -> new StatusDefinition(
                        s.name(), "Open", "NCR-8D Quality", "warning",
                        "Non-Conformance Report was opened following a failed AQL inspection or warehouse defect.",
                        "Perform 8D D4 Root Cause Analysis and document findings in the NCR inspector.",
                        false
                );
                case InAnalizaCauzei -> new StatusDefinition(
                        s.name(), "Root Cause Analysis", "NCR-8D Quality", "warning",
                        "Quality engineering is investigating the underlying root cause (8D Discipline D4).",
                        "Assign a Corrective & Preventive Action (CAPA — 8D D5) with a target due date.",
                        false
                );
                case ActiuneCorectivaInCurs -> new StatusDefinition(
                        s.name(), "CAPA In Progress", "NCR-8D Quality", "info",
                        "Corrective and preventive actions have been assigned to the vendor or internal team (8D D5–D6).",
                        "Verify containment effectiveness, escalate if overdue, or close once validated.",
                        false
                );
                case Verificat -> new StatusDefinition(
                        s.name(), "Verified", "NCR-8D Quality", "success",
                        "Effectiveness of the corrective action has been confirmed by Quality Assurance.",
                        "Proceed to formal NCR closure (8D D8).",
                        false
                );
                case Escaladat -> new StatusDefinition(
                        s.name(), "Escalated", "NCR-8D Quality", "destructive",
                        "Critical or overdue quality issue escalated to senior supply chain leadership.",
                        "Resume root cause analysis (Re-open), assign CAPA directly, or cancel if duplicate.",
                        false,
                        List.of("InAnalizaCauzei", "ActiuneCorectivaInCurs", "Anulat")
                );
                case Inchis -> new StatusDefinition(
                        s.name(), "Closed", "NCR-8D Quality", "secondary",
                        "Non-Conformance Report is resolved, verified, and archived for ISO 9001 audit.",
                        "Immutable quality audit record.",
                        true
                );
                case Anulat -> new StatusDefinition(
                        s.name(), "Cancelled", "NCR-8D Quality", "secondary",
                        "Non-Conformance Report was voided as a duplicate or false positive.",
                        "Terminal audit record retained for ISO 9001 traceability.",
                        true
                );
            });
        }

        // 6. Suppliers / AVL (StareFurnizor)
        for (StareFurnizor s : StareFurnizor.values()) {
            map.put(s.name(), switch (s) {
                case Candidat -> new StatusDefinition(
                        s.name(), "Candidate", "Supplier (AVL)", "warning",
                        "Prospective vendor registered in master data but not yet qualified for Purchase Orders.",
                        "Complete compliance evaluation and approve onto the Approved Vendor List (AVL).",
                        false
                );
                case InEvaluare -> new StatusDefinition(
                        s.name(), "In Evaluation", "Supplier (AVL)", "warning",
                        "Vendor documentation, financial stability, and quality certifications are under review.",
                        "Approve vendor to enable PO creation or reject/block if non-compliant.",
                        false
                );
                case Aprobat, Calificat -> new StatusDefinition(
                        s.name(), s == StareFurnizor.Calificat ? "Qualified" : "Approved", "Supplier (AVL)", "success",
                        "Vendor is active on the Approved Vendor List (AVL) and authorized to receive Purchase Orders.",
                        "Master data (IBAN, currency, name) remains editable by Quality/Admin; monitor AQL score.",
                        false
                );
                case Conditionat -> new StatusDefinition(
                        s.name(), "Conditional", "Supplier (AVL)", "warning",
                        "Vendor is approved under heightened AQL inspection or corrective monitoring conditions.",
                        "Verify open NCRs and re-evaluate qualification after next delivery lots.",
                        false
                );
                case Suspendat -> new StatusDefinition(
                        s.name(), "Suspended", "Supplier (AVL)", "destructive",
                        "Vendor ordering privileges are temporarily paused due to quality or delivery breaches.",
                        "Use Re-evaluate Vendor to move back to In Evaluation once open NCR-8D cases are resolved.",
                        false,
                        List.of("InEvaluare", "Blocat")
                );
                case Blocat -> new StatusDefinition(
                        s.name(), "Blocked", "Supplier (AVL)", "destructive",
                        "Vendor is strictly blocked from new Purchase Orders and automated procurement.",
                        "Quality/Admin leadership may trigger audited Re-evaluation to reinstate vendor review.",
                        false,
                        List.of("InEvaluare")
                );
            });
        }

        // 7. Quality Inspections (StareInspectie) & Verdicts (Verdict)
        for (StareInspectie s : StareInspectie.values()) {
            map.putIfAbsent(s.name(), switch (s) {
                case Programata -> new StatusDefinition(
                        s.name(), "Scheduled", "Quality Inspection", "warning",
                        "Inbound AQL quality inspection is scheduled for an arriving shipment lot.",
                        "Assign a QA inspector and execute sampling upon dock arrival.",
                        false
                );
                case InspectorAlocat -> new StatusDefinition(
                        s.name(), "Inspector Assigned", "Quality Inspection", "info",
                        "A Quality Assurance engineer has been assigned to inspect this lot.",
                        "Record sampling results and issue an AQL verdict.",
                        false
                );
                case InDesfasurare -> new StatusDefinition(
                        s.name(), "In Progress", "Quality Inspection", "info",
                        "AQL sampling and defect measurement are currently underway.",
                        "Submit final verdict (Conforming / Non-Conforming) to release or quarantine the lot.",
                        false
                );
                case Conforma -> new StatusDefinition(
                        s.name(), "Conforming", "Quality Inspection", "success",
                        "Sampled units passed AQL acceptance criteria within allowed defect limits.",
                        "Lot is cleared for warehouse stock release and NIR reconciliation.",
                        true
                );
                case Neconforma -> new StatusDefinition(
                        s.name(), "Non-Conforming", "Quality Inspection", "destructive",
                        "Defects exceeded the AQL threshold; lot is quarantined.",
                        "An NCR-8D Non-Conformance Report is automatically triggered for root cause and CAPA.",
                        true
                );
                case InReinspectie -> new StatusDefinition(
                        s.name(), "Re-Inspection", "Quality Inspection", "warning",
                        "Lot is undergoing secondary sampling or 100% sorting following an initial border-line result.",
                        "Complete re-inspection to determine final release or rejection.",
                        false
                );
                case Inchisa -> new StatusDefinition(
                        s.name(), "Closed", "Quality Inspection", "secondary",
                        "Inspection protocol is finalized and signed off.",
                        "Immutable QA audit record.",
                        true
                );
                case Anulata -> new StatusDefinition(
                        s.name(), "Cancelled", "Quality Inspection", "destructive",
                        "Scheduled inspection was cancelled (e.g., shipment cancelled or exempt).",
                        "No further QA actions required.",
                        true
                );
            });
        }

        for (Verdict v : Verdict.values()) {
            map.putIfAbsent(v.name(), switch (v) {
                case Conforma, Acceptat, Admis -> new StatusDefinition(
                        v.name(), v == Verdict.Acceptat ? "Accepted" : "Conforming", "AQL Verdict", "success",
                        "Lot met ISO 2859-1 AQL quality criteria and is approved for warehouse inventory.",
                        "Goods are released from quarantine into active stock.",
                        true
                );
                case Neconforma, Respins -> new StatusDefinition(
                        v.name(), v == Verdict.Respins ? "Rejected" : "Non-Conforming", "AQL Verdict", "destructive",
                        "Lot failed AQL inspection due to defect count exceeding acceptance criteria.",
                        "Lot remains quarantined; follow up on the linked NCR-8D case.",
                        true
                );
                case InReanaliza -> new StatusDefinition(
                        v.name(), "Under Review", "AQL Verdict", "warning",
                        "Borderline AQL result escalated for engineering disposition.",
                        "QA Manager must issue a final Accept, Conditional, or Reject verdict.",
                        false
                );
                case Conditionat -> new StatusDefinition(
                        v.name(), "Conditional", "AQL Verdict", "warning",
                        "Lot accepted under deviation/concession with vendor corrective notice.",
                        "Monitor subsequent deliveries from this vendor closely.",
                        true
                );
                case InAsteptare -> new StatusDefinition(
                        v.name(), "Pending", "AQL Verdict", "warning",
                        "Inspection verdict has not been finalized yet.",
                        "Complete sampling checklist to record final verdict.",
                        false
                );
            });
        }

        // 8. Lot States & Quality Results
        for (StareLot s : StareLot.values()) {
            map.putIfAbsent(s.name(), switch (s) {
                case Planificat -> new StatusDefinition(
                        s.name(), "Planned", "Shipment Lot", "secondary",
                        "Delivery lot scheduled under an active Purchase Order.",
                        "Awaiting vendor dispatch notification.",
                        false
                );
                case Expediat -> new StatusDefinition(
                        s.name(), "Shipped", "Shipment Lot", "info",
                        "Vendor has dispatched this lot; goods are en route.",
                        "Receive at warehouse dock upon physical arrival.",
                        false
                );
                case SositInDepozit -> new StatusDefinition(
                        s.name(), "Arrived at Warehouse", "Shipment Lot", "info",
                        "Lot has physically arrived at the receiving dock.",
                        "Perform AQL quality check or generate Goods Receipt (NIR).",
                        false
                );
                case InCarantina -> new StatusDefinition(
                        s.name(), "Quarantined", "Shipment Lot", "warning",
                        "Lot is held in quality quarantine pending AQL inspection verdict.",
                        "Cannot be consumed or posted to unrestricted stock until QA releases it.",
                        false
                );
                case EliberatInStoc -> new StatusDefinition(
                        s.name(), "Released to Stock", "Shipment Lot", "success",
                        "Lot passed inspection and is available in unrestricted warehouse inventory.",
                        "Eligible for NIR accounting posting and 3-Way Match.",
                        true
                );
                case Respins -> new StatusDefinition(
                        s.name(), "Rejected", "Shipment Lot", "destructive",
                        "Lot failed receiving/quality standards and was rejected.",
                        "Coordinate vendor return (RMA) and link to NCR-8D.",
                        true
                );
                case Returnat -> new StatusDefinition(
                        s.name(), "Returned", "Shipment Lot", "secondary",
                        "Rejected lot has been returned to the supplier.",
                        "Ensure supplier credit note offsets any open invoice.",
                        true
                );
                case Anulat -> new StatusDefinition(
                        s.name(), "Cancelled", "Shipment Lot", "destructive",
                        "Planned lot was cancelled prior to delivery.",
                        "No further warehouse action needed.",
                        true
                );
            });
        }

        for (RezultatCalitateLot r : RezultatCalitateLot.values()) {
            map.putIfAbsent(r.name(), switch (r) {
                case Conform -> new StatusDefinition(
                        r.name(), "Conforming", "Lot Quality", "success",
                        "Lot passed AQL quality inspection with zero critical breaches.",
                        "Cleared for unrestricted inventory release.",
                        true
                );
                case Neconform -> new StatusDefinition(
                        r.name(), "Non-Conforming", "Lot Quality", "destructive",
                        "Lot failed quality inspection criteria.",
                        "Quarantined; requires NCR-8D disposition.",
                        true
                );
                case Scutit -> new StatusDefinition(
                        r.name(), "Exempt (Skip-Lot)", "Lot Quality", "info",
                        "Lot was exempt from AQL sampling under trusted Grade-A vendor Skip-Lot policy.",
                        "Proceed directly to Goods Receipt (NIR).",
                        true
                );
            });
        }

        // 9. Supplier Grades (Calificativ)
        for (Calificativ c : Calificativ.values()) {
            map.putIfAbsent("GRADE_" + c.name(), switch (c) {
                case A -> new StatusDefinition(
                        "GRADE_A", "Grade A", "Supplier Rating", "success",
                        "Top-tier AVL supplier with >98% conformance and on-time delivery; eligible for Skip-Lot.",
                        "Preferred vendor for automated procurement.",
                        false
                );
                case B -> new StatusDefinition(
                        "GRADE_B", "Grade B", "Supplier Rating", "info",
                        "Reliable supplier meeting standard SLA and AQL thresholds.",
                        "Standard AQL sampling applies on inbound lots.",
                        false
                );
                case C -> new StatusDefinition(
                        "GRADE_C", "Grade C", "Supplier Rating", "warning",
                        "Underperforming supplier with recurring minor variances or delays.",
                        "Tightened AQL inspection and periodic CAPA review required.",
                        false
                );
                case D -> new StatusDefinition(
                        "GRADE_D", "Grade D", "Supplier Rating", "destructive",
                        "High-risk supplier failing quality or compliance standards.",
                        "Candidate for suspension or AVL blocking until corrective audit passes.",
                        false
                );
            });
        }

        // Legacy/UI alias compatibility
        map.putIfAbsent("Reconciliata", map.get("Reconciliat"));
        map.putIfAbsent("BlocataDiscrepante", map.get("Blocata"));
        map.putIfAbsent("Transmis", map.get("TransmisLaBanca"));
        map.putIfAbsent("InAnaliza", map.get("InAnalizaCauzei"));
        map.putIfAbsent("ActiuniStabilite", map.get("ActiuneCorectivaInCurs"));
        map.putIfAbsent("INCHIS", map.get("Inchis"));
        map.putIfAbsent("DESCHIS", map.get("Deschis"));

        Map<String, StatusDefinition> unmodifiable = Collections.unmodifiableMap(map);
        List<PipelineDefinition> pipelines = buildPipelines();
        List<GovernanceRule> governanceRules = buildGovernanceRules();
        this.cachedDictionary = new DictionaryResponse(
                "1.1",
                unmodifiable.size(),
                unmodifiable,
                pipelines,
                governanceRules
        );
    }

    private List<PipelineDefinition> buildPipelines() {
        return List.of(
                new PipelineDefinition(
                        "purchase-orders",
                        "Purchase Order Lifecycle (P2P)",
                        "Procurement",
                        "/procurement/orders",
                        "status",
                        "End-to-end procurement flow from draft requisition through budget authorization, vendor commitment, logistics transit, warehouse receipt, and archival closure.",
                        List.of("Solicitat", "Aprobat", "Confirmat", "InTranzit", "ReceptionatPartial", "Receptionat", "Inchis"),
                        List.of("Refuzat", "Anulat"),
                        List.of(
                                new PipelineTransition("Solicitat", "Aprobat", "Approve PO (<=50k Procurement / >50k Admin)", "happy"),
                                new PipelineTransition("Aprobat", "Confirmat", "Confirm Vendor Promised Delivery Date", "happy"),
                                new PipelineTransition("Confirmat", "InTranzit", "Register Shipment Dispatch (Carrier + AWB)", "happy"),
                                new PipelineTransition("InTranzit", "ReceptionatPartial", "Record Partial Lot Receipt (triggers NIR)", "happy"),
                                new PipelineTransition("InTranzit", "Receptionat", "Record Full Receipt (triggers NIR)", "happy"),
                                new PipelineTransition("ReceptionatPartial", "Receptionat", "Receive Remaining Lots", "happy"),
                                new PipelineTransition("Receptionat", "Inchis", "Close & Archive PO", "happy"),
                                new PipelineTransition("Aprobat", "Solicitat", "Return to Draft (Revision before dispatch)", "escape"),
                                new PipelineTransition("ReceptionatPartial", "Inchis", "Close Short (Close partially delivered PO)", "escape"),
                                new PipelineTransition("Solicitat", "Refuzat", "Reject Requisition", "terminal"),
                                new PipelineTransition("Confirmat", "Anulat", "Cancel Order (cancels unreceived lots)", "terminal")
                        )
                ),
                new PipelineDefinition(
                        "invoices",
                        "Supplier Invoices & 3-Way Match (AP)",
                        "Finance",
                        "/finance/invoices",
                        "",
                        "Accounts Payable verification pipeline matching Supplier Invoice against Purchase Order and Warehouse Goods Receipts (NIR) within ±2% tolerance.",
                        List.of("Inregistrata", "InVerificare", "AprobataLaPlata", "PartialPlatita", "Platita"),
                        List.of("Blocata", "Contestata", "Anulata"),
                        List.of(
                                new PipelineTransition("Inregistrata", "InVerificare", "Run 3-Way Match Verification", "happy"),
                                new PipelineTransition("InVerificare", "AprobataLaPlata", "Pass 3-Way Match (±2% tolerance)", "happy"),
                                new PipelineTransition("AprobataLaPlata", "PartialPlatita", "Execute Partial Payment Order", "happy"),
                                new PipelineTransition("AprobataLaPlata", "Platita", "Execute Full Payment Order", "happy"),
                                new PipelineTransition("PartialPlatita", "Platita", "Settle Remaining Open Balance", "happy"),
                                new PipelineTransition("InVerificare", "Blocata", "Discrepancy Detected (>2% variance)", "terminal"),
                                new PipelineTransition("Blocata", "AprobataLaPlata", "Approve with Variance Override (Audited)", "escape"),
                                new PipelineTransition("Blocata", "Contestata", "Open Formal Vendor Dispute", "terminal"),
                                new PipelineTransition("Contestata", "InVerificare", "Resolve Dispute & Resume 3-Way Match", "escape"),
                                new PipelineTransition("Inregistrata", "Anulata", "Cancel Unpaid Invoice", "terminal")
                        )
                ),
                new PipelineDefinition(
                        "nir",
                        "Goods Receipts (NIR) & GL Posting",
                        "Finance & Warehouse",
                        "/finance/nir",
                        "",
                        "Warehouse inventory intake notes generated automatically upon lot receipt or manually recorded, reconciled with invoices, and posted immutably to the General Ledger.",
                        List.of("Generat", "InReconciliere", "Reconciliat", "Contabilizat"),
                        List.of("CuDiscrepante", "Stornat"),
                        List.of(
                                new PipelineTransition("Generat", "InReconciliere", "Start Invoice Reconciliation", "happy"),
                                new PipelineTransition("InReconciliere", "Reconciliat", "Confirm Quantity & Value Match", "happy"),
                                new PipelineTransition("Reconciliat", "Contabilizat", "Post to General Ledger (Immutable)", "happy"),
                                new PipelineTransition("InReconciliere", "CuDiscrepante", "Flag Receipt Variance", "terminal"),
                                new PipelineTransition("Generat", "Stornat", "Reverse NIR (Audit Reason)", "escape"),
                                new PipelineTransition("CuDiscrepante", "Stornat", "Reverse Discrepant NIR", "escape")
                        )
                ),
                new PipelineDefinition(
                        "payments",
                        "Payment Orders & Stripe Treasury",
                        "Finance & Treasury",
                        "/finance/payments",
                        "status",
                        "Four-Eyes treasury disbursement workflow ensuring creator != approver before Stripe PaymentIntent / bank settlement execution.",
                        List.of("Creat", "InAprobare", "Aprobat", "TransmisLaBanca", "Executat"),
                        List.of("RespinsDeBanca", "Anulat"),
                        List.of(
                                new PipelineTransition("Creat", "InAprobare", "Queue for Four-Eyes Approval", "happy"),
                                new PipelineTransition("InAprobare", "Aprobat", "Approve Payment Order (Different User)", "happy"),
                                new PipelineTransition("Aprobat", "TransmisLaBanca", "Initiate Stripe PaymentIntent / Bank Rail", "happy"),
                                new PipelineTransition("TransmisLaBanca", "Executat", "Stripe Webhook / Settlement Confirmed", "happy"),
                                new PipelineTransition("TransmisLaBanca", "RespinsDeBanca", "Card Declined / 3DS Failed / Bank Reject", "terminal"),
                                new PipelineTransition("RespinsDeBanca", "TransmisLaBanca", "Retry Settlement via Pay / Fix", "escape"),
                                new PipelineTransition("Creat", "Anulat", "Cancel Payment Order", "escape")
                        )
                ),
                new PipelineDefinition(
                        "ncr",
                        "Non-Conformance Reports (NCR-8D)",
                        "Quality Assurance",
                        "/quality/ncr",
                        "",
                        "ISO 9001 8D corrective action lifecycle triggered automatically when an inbound lot fails AQL quality inspection.",
                        List.of("Deschis", "InAnalizaCauzei", "ActiuneCorectivaInCurs", "Verificat", "Inchis"),
                        List.of("Escaladat", "Anulat"),
                        List.of(
                                new PipelineTransition("Deschis", "InAnalizaCauzei", "Record Root Cause Analysis (8D D4)", "happy"),
                                new PipelineTransition("InAnalizaCauzei", "ActiuneCorectivaInCurs", "Assign CAPA Action & Due Date (8D D5)", "happy"),
                                new PipelineTransition("ActiuneCorectivaInCurs", "Verificat", "Verify CAPA Effectiveness (8D D7)", "happy"),
                                new PipelineTransition("Verificat", "Inchis", "Close & Archive NCR (8D D8)", "happy"),
                                new PipelineTransition("InAnalizaCauzei", "Escaladat", "Escalate to Quality Management", "terminal"),
                                new PipelineTransition("Escaladat", "InAnalizaCauzei", "Re-open Root Cause Analysis", "escape"),
                                new PipelineTransition("Escaladat", "ActiuneCorectivaInCurs", "Assign Direct CAPA Plan", "escape"),
                                new PipelineTransition("Verificat", "InAnalizaCauzei", "Re-open if CAPA Ineffective", "escape"),
                                new PipelineTransition("Deschis", "Anulat", "Cancel Duplicate / False Positive", "escape")
                        )
                ),
                new PipelineDefinition(
                        "suppliers",
                        "Supplier Qualification (AVL)",
                        "Quality & Procurement",
                        "/quality/suppliers",
                        "",
                        "Approved Vendor List governance controlling which suppliers may receive Purchase Orders based on compliance audit and monthly AQL scorecards.",
                        List.of("Candidat", "InEvaluare", "Aprobat"),
                        List.of("Conditionat", "Suspendat", "Blocat"),
                        List.of(
                                new PipelineTransition("Candidat", "InEvaluare", "Submit Compliance Dossier", "happy"),
                                new PipelineTransition("InEvaluare", "Aprobat", "Approve onto AVL", "happy"),
                                new PipelineTransition("Aprobat", "Conditionat", "Monthly Scorecard Grade C", "terminal"),
                                new PipelineTransition("Conditionat", "Aprobat", "3 Consecutive Months Grade B or Higher", "escape"),
                                new PipelineTransition("Conditionat", "Suspendat", "2 Consecutive Non-Conforming Inspections", "terminal"),
                                new PipelineTransition("Suspendat", "InEvaluare", "Re-evaluate Vendor after Audit", "escape"),
                                new PipelineTransition("Blocat", "InEvaluare", "Audited Unblock & Re-evaluation (Admin/QA)", "escape")
                        )
                )
        );
    }

    private List<GovernanceRule> buildGovernanceRules() {
        return List.of(
                new GovernanceRule(
                        "po-threshold",
                        "Purchase Order Approval Threshold",
                        "Procurement",
                        "50,000 RON",
                        "Orders up to 50,000 RON may be approved by Procurement Officers or Admin. Orders above 50,000 RON strictly require System Admin authorization."
                ),
                new GovernanceRule(
                        "three-way-match",
                        "3-Way Match Tolerance Band",
                        "Finance (AP)",
                        "±2.0% Qty & Price",
                        "Automated reconciliation compares ex-VAT Purchase Order lines, aggregated Warehouse NIR receipts, and Supplier Invoice lines. Variances exceeding ±2% block payment unless an audited Variance Override is applied."
                ),
                new GovernanceRule(
                        "four-eyes",
                        "Four-Eyes Treasury Control",
                        "Treasury & Security",
                        "Creator != Approver",
                        "Payment Orders cannot be approved by the same user who created them (enforced on backend via JWT identity). Executed payments are immutable."
                ),
                new GovernanceRule(
                        "accounting-immutability",
                        "Statutory Document Immutability",
                        "Audit & Compliance",
                        "Locked States",
                        "Posted NIRs (Contabilizat), Paid Invoices (Platita), Executed Payments (Executat), and Closed POs/NCRs (Inchis) cannot be edited directly. Corrections require audited reversals (Stornare) or credit notes."
                ),
                new GovernanceRule(
                        "aql-auto-ncr",
                        "ISO 2859-1 AQL & Auto-NCR",
                        "Quality Assurance",
                        "Auto-Triggered",
                        "Non-conforming AQL inspection verdicts automatically open an NCR-8D case and increment the vendor's consecutive failure counter. Two consecutive failures in Conditional status auto-suspend the supplier."
                ),
                new GovernanceRule(
                        "multi-currency-fx",
                        "Enterprise Multi-Currency FX",
                        "Finance & Reporting",
                        "ECB / BNR Reference",
                        "Orders, invoices, and payments retain their native transaction currency (RON, EUR, USD). Executive Dashboard aggregates use live ECB/BNR reference rates with BigDecimal HALF_UP precision."
                )
        );
    }

    public DictionaryResponse getDictionary() {
        return cachedDictionary;
    }
}
