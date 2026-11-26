package al.hackathon.onboarding.extraction;

import al.hackathon.onboarding.domain.EvidenceItem;

/** Agent 2 — Evidence Extractor: unstructured evidence → validated, cited {@code Fact}s. */
public interface EvidenceExtractor {

    ExtractionResult extract(EvidenceItem item);
}
