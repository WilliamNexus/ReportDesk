/*
 * ReportDesk - Enterprise-grade player reporting and evidence system.
 * Copyright (C) 2026 William
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published
 * by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.reportdesk.nativeform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.reportdesk.config.PluginConfig;
import com.reportdesk.service.NativeDialogBridge;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class NativeFormCoreTest {

  // -------------------- NativeFormSupport --------------------

  @Test
  void clientProtocolCompatibilityFollowsConfiguredMinimum() {
    assertFalse(NativeFormSupport.isClientProtocolCompatible(770, 771), "1.21.5 (770) is below 1.21.6");
    assertTrue(NativeFormSupport.isClientProtocolCompatible(771, 771), "1.21.6 (771) matches");
    assertTrue(NativeFormSupport.isClientProtocolCompatible(800, 771), "newer client allowed");
    assertTrue(NativeFormSupport.isClientProtocolCompatible(-1, 771), "unknown protocol allowed");
    assertFalse(NativeFormSupport.isClientProtocolCompatible(771, 772), "custom min protocol respected");
  }

  @Test
  void escapeMmNeutralizesMiniMessageTagsAndBackslashes() {
    String malicious = "<click:run_command:/op>hi</click> <bold>x";
    String escaped = NativeFormSupport.escapeMm(malicious);
    assertEquals("\\<click:run_command:/op>hi\\</click> \\<bold>x", escaped);

    String expectedLiteral = String.join("", "\\", "\\", "\\", "<red>");
    assertEquals(expectedLiteral, NativeFormSupport.escapeMm("\\<red>"));
    assertEquals("", NativeFormSupport.escapeMm(null));
    assertEquals("", NativeFormSupport.escapeMm(""));
  }

  @Test
  void truncateAndCleanLabelEnforceBoundsAndSingleLine() {
    assertEquals("abcd", NativeFormSupport.truncate("abcdef", 4));
    assertEquals("ab", NativeFormSupport.truncate("ab", 5));
    assertEquals("", NativeFormSupport.truncate(null, 5));

    String cleaned = NativeFormSupport.cleanLabel("  Steve\n<admin>\r\n  ", 10);
    assertFalse(cleaned.contains("\n"));
    assertFalse(cleaned.contains("\r"));
    assertTrue(cleaned.length() <= 10);
  }

  // -------------------- NativeFormSpec --------------------

  @Test
  void inputSpecsValidateAndDefensivelyCopy() {
    assertThrows(IllegalArgumentException.class,
        () -> NativeFormSpec.InputSpec.text(" ", "label", 300, "", 100));
    assertThrows(IllegalArgumentException.class,
        () -> NativeFormSpec.InputSpec.text("key", "label", 0, "", 100));
    assertThrows(IllegalArgumentException.class,
        () -> NativeFormSpec.InputSpec.singleOption("cat", "label", 300, List.of()));

    List<NativeFormSpec.OptionSpec> options = new ArrayList<>();
    options.add(NativeFormSpec.OptionSpec.of("cheat", "Cheats", true));
    NativeFormSpec.InputSpec spec =
        NativeFormSpec.InputSpec.singleOption("cat", "Category", 300, options);
    options.add(NativeFormSpec.OptionSpec.of("other", "Other"));
    assertEquals(1, spec.options().size(), "options list must be defensively copied");
    assertThrows(UnsupportedOperationException.class,
        () -> spec.options().add(NativeFormSpec.OptionSpec.of("x", "X")));

    NativeFormSpec.InputSpec multi =
        NativeFormSpec.InputSpec.multiline("detail", "Detail", 320, "hello", 200, 4, 72);
    assertEquals(NativeFormSpec.InputKind.MULTILINE_TEXT, multi.kind());
    assertEquals(4, multi.maxLines());
    assertEquals(Integer.valueOf(72), multi.height());
    assertNull(multi.options().stream().findFirst().orElse(null));
  }

  @Test
  void dialogSpecsValidateInvariantsAndStayImmutable() {
    NativeFormSpec.ButtonSpec submit = NativeFormSpec.ButtonSpec.of("submit", "Submit");
    assertEquals("", submit.tooltip());

    assertThrows(IllegalArgumentException.class,
        () -> NativeFormSpec.DialogSpec.form("Title", List.of(), List.of(), List.of(), null));

    NativeFormSpec.DialogSpec menu =
        NativeFormSpec.DialogSpec.menu("Title", List.of("line"), List.of(submit), null, 0);
    assertEquals(1, menu.columns());
    assertEquals(NativeFormSpec.ScreenKind.MENU, menu.kind());
    assertThrows(UnsupportedOperationException.class,
        () -> menu.bodyLines().add("other"));

    NativeFormSpec.DialogSpec notice = NativeFormSpec.DialogSpec.notice("T", List.of("b"), null);
    assertEquals(1, notice.buttons().size(), "notice with null button gets a default close button");
  }

  // -------------------- NativeFormGuards --------------------

  @Test
  void onceTokenCanOnlyBeConsumedOnceAndLruEvictsOldest() {
    NativeFormGuards guards = new NativeFormGuards(16);
    assertFalse(guards.tryConsume(null));
    assertFalse(guards.tryConsume("  "));
    assertTrue(guards.tryConsume("token-a"));
    assertFalse(guards.tryConsume("token-a"));
    assertTrue(guards.isConsumed("token-a"));

    for (int i = 0; i < 20; i++) {
      assertTrue(guards.tryConsume("bulk-" + i));
    }
    assertTrue(guards.consumedTokenCount() <= 16, "token cache stays bounded");
    assertTrue(guards.tryConsume("token-a"), "evicted oldest token may be consumed again");
  }

  @Test
  void cooldownIsAtomicAndRespectsForgetAndPrune() {
    NativeFormGuards guards = new NativeFormGuards();
    UUID uuid = UUID.randomUUID();
    long cooldown = 1500L;

    assertTrue(guards.checkAndMarkCooldown(uuid, cooldown, 10_000L));
    assertFalse(guards.checkAndMarkCooldown(uuid, cooldown, 11_000L), "within cooldown rejected");
    assertEquals(10_000L, guards.lastSubmitAt(uuid), "rejected attempt does not extend cooldown");
    assertTrue(guards.checkAndMarkCooldown(uuid, cooldown, 11_500L), "boundary >= cooldown allowed");

    guards.forget(uuid);
    assertNull(guards.lastSubmitAt(uuid));
    assertTrue(guards.checkAndMarkCooldown(uuid, cooldown, 12_000L), "forget resets cooldown");

    assertFalse(guards.checkAndMarkCooldown(null, cooldown, 12_000L));
    assertTrue(guards.checkAndMarkCooldown(uuid, 0L, 12_100L), "zero cooldown never blocks");

    guards.pruneCooldowns(50_000L, 1_000L);
    assertNull(guards.lastSubmitAt(uuid), "prune removes stale cooldown entries");
  }

  // -------------------- Bridge graceful degradation --------------------

  @Test
  void bridgeIsUnavailableWithoutPaperDialogApiAndDegradesSafely() {
    NativeDialogBridge bridge =
        new NativeDialogBridge(Logger.getLogger(NativeFormCoreTest.class.getName()));
    // Test runtime is Spigot 1.20.1 API (no io.papermc.paper.dialog classes).
    assertFalse(bridge.available());
    assertTrue(bridge.statusDetail() != null && !bridge.statusDetail().isBlank());
    assertEquals(-1, bridge.clientProtocol(null));
    assertFalse(bridge.supports(null, 771));

    NativeFormSpec.DialogSpec spec =
        NativeFormSpec.DialogSpec.notice("T", List.of("b"), NativeFormSpec.ButtonSpec.of("ok", "OK"));
    assertFalse(bridge.show(null, spec, Map.of(), PluginConfig.NativeForms.defaults()));
  }
}
