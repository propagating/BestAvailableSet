/*
 * Copyright (c) 2026, propagating <propagating@protonmail.com>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.bestavailabledamage.build;

import java.util.List;
import java.util.Optional;

/**
 * A rule that reserves loadout slots: given the plain ranked loadouts and the target, it
 * returns the builds it guarantees (usually zero or one). Returned loadouts carry a
 * {@code reason}; the builder de-duplicates them against each other and the plain builds.
 *
 * <p>The shipped rules are {@link LoadoutBuilder#standardBuilds()}: {@link LayeredBuilds}
 * composes the overlay rules through their finer-grained methods, so those rules'
 * {@link #make} is only reached when one is registered on its own, as each rule's tests do.
 */
public interface GuaranteedBuild
{
	List<Loadout> make(BuildContext ctx);

	/** The one build a single optional overlay yields on its own: the overlay on the top plain loadout. */
	static List<Loadout> onTopPlain(Optional<SlotOverlay> overlay, BuildContext ctx)
	{
		return overlay
			.map(o -> List.of(o.applyTo(ctx.topPlain()).guaranteed(o.getReason())))
			.orElse(List.of());
	}
}
