/*
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.flags

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import org.junit.Test
import org.thoughtcrime.securesms.BuildConfig

class PetasosFlagsTest {
  @Test
  fun `settings and project log are available in both editions`() {
    assertThat(PetasosFlags.appUpdatesInCollieSettings).isTrue()
    assertThat(PetasosFlags.setupChecklist).isTrue()
    assertThat(PetasosFlags.projectLog).isTrue()
    assertThat(PetasosFlags.hardeningSettings).isTrue()
  }

  @Test
  fun `group admission and attachment removal remain Beta-only`() {
    assertThat(PetasosFlags.groupAdmission).isEqualTo(BuildConfig.TRAILBLAZER_BETA)
    assertThat(PetasosFlags.attachmentRemoval).isEqualTo(BuildConfig.TRAILBLAZER_BETA)
  }
}
