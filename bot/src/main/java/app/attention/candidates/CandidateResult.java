package app.attention.candidates;

import java.util.List;

/**
 * @param selected eligible candidates, strongest first, at most {@link CandidateEngine#MAX_RECIPIENTS}; batches of
 *                 {@link CandidateEngine#CAP} (DEV-19)
 * @param overflow eligible candidates beyond that ceiling; shown in the inbox only (V-AUTH-06)
 * @param excluded members removed by their own NEVER/IGNORE settings
 * @param denied   members removed because they cannot see the message (or access is unknown)
 */
public record CandidateResult(List<Candidate> selected, List<Candidate> overflow, int excluded, int denied, List<Candidate> noAccess) {

	/** @param noAccess members whose rules matched but who cannot see the message: only admin-approved sharing may reach them (P64) */
	public CandidateResult {
		noAccess = List.copyOf(noAccess);
	}

	public CandidateResult(List<Candidate> selected, List<Candidate> overflow, int excluded, int denied) {
		this(selected, overflow, excluded, denied, List.of());
	}
}
