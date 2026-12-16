package pl.wsb.likely.market.api;

import pl.wsb.likely.market.entity.Outcome;

/** What the creator decides: an outcome, or CANCEL to refund everybody. */
public enum ResolutionChoice {
    YES(Outcome.YES),
    NO(Outcome.NO),
    CANCEL(null);

    private final Outcome outcome;

    ResolutionChoice(Outcome outcome) {
        this.outcome = outcome;
    }

    /** The outcome for YES and NO; null for CANCEL. */
    public Outcome outcome() {
        return outcome;
    }
}
