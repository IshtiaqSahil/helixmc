package net.helixmc.api.model;

/**
 * Outcome of {@code CoreService.deposit}.
 *
 * @param deposited shards actually taken from the player and added (0 if refused)
 * @param newHealth the clan's Core health after the deposit
 * @param refusal null on success, otherwise a short reason a plugin can show the player
 */
public record DepositResult(int deposited, long newHealth, String refusal) {
    public boolean success() {
        return refusal == null && deposited > 0;
    }

    public static DepositResult refused(String reason, long currentHealth) {
        return new DepositResult(0, currentHealth, reason);
    }
}
