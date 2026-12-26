package com.rpgengine.app.domain.memory

import org.junit.Assert.assertEquals
import org.junit.Test

class PlotTitleNormalizerTest {
    @Test
    fun punctuationSpacingAndPossessiveParticleDoNotCreateDuplicates() {
        assertEquals(
            PlotTitleNormalizer.normalize("他们归期"),
            PlotTitleNormalizer.normalize("“他们的归期”")
        )
    }
}
