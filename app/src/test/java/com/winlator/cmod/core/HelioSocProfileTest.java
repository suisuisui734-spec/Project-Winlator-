package com.winlator.cmod.core;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HelioSocProfileTest {
    @Test
    public void detectsMt6789WithMaliG57() {
        assertTrue(HelioSocProfile.isG99G100MaliTarget(
                "MT6789V", "mt6789", "unknown", "device", "Mali-G57 MC2"));
    }

    @Test
    public void detectsExplicitHelioNameWhenSocCodeIsNotExposed() {
        assertTrue(HelioSocProfile.isG99G100MaliTarget(
                "MediaTek Helio G100", "unknown", "unknown", "device", "Mali-G57"));
        assertTrue(HelioSocProfile.isG99G100MaliTarget(
                "Helio G99", "unknown", "unknown", "device", "Mali G57 MC2"));
    }

    @Test
    public void rejectsMt6789WhenRendererIsNotMaliG57() {
        assertFalse(HelioSocProfile.isG99G100MaliTarget(
                "MT6789", "mt6789", "unknown", "device", "Adreno 610"));
    }

    @Test
    public void rejectsMaliG57OnUnrelatedSoc() {
        assertFalse(HelioSocProfile.isG99G100MaliTarget(
                "Unrelated SoC", "generic", "board-x", "device-y", "Mali-G57 MC2"));
    }

    @Test
    public void rejectsIncompleteHardwareInformation() {
        assertFalse(HelioSocProfile.isG99G100MaliTarget(
                "MT6789", "mt6789", "unknown", "device", "Unavailable"));
    }
}
