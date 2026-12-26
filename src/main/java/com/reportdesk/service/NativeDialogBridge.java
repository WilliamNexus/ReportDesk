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

package com.reportdesk.service;

import com.reportdesk.config.PluginConfig;
import com.reportdesk.nativeform.NativeFormSpec;
import com.reportdesk.nativeform.NativeFormSupport;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.temporal.TemporalAmount;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Pure-reflection bridge to Paper's native Dialog API ({@code io.papermc.paper.dialog}, added in
 * Paper 1.21.7 for the Minecraft 1.21.6+ client dialog feature).
 *
 * <p><b>Why reflection only:</b> this plugin compiles against Spigot 1.20.1 and shades its own
 * Kyori Adventure under a relocated package. Linking directly against Paper's {@code Component},
 * {@code Dialog} or {@code net.kyori} callbacks would either fail to load on Spigot 1.20 / Paper 1.20
 * or mix relocated and server-side Adventure classes. Every Paper/Adventure call below is resolved
 * through {@link Class#forName(String)} on the server classloader at runtime, so none of those types
 * ever appear in this class's bytecode signatures.
 *
 * <p><b>Trust model:</b> each button's callback is a JDK {@link Proxy} closing over the server-side
 * {@link ButtonHandler} chosen by ReportDesk for that button id. The client never sends an action
 * name back; it only sends input field values, which the service validates and bounds.
 */
public final class NativeDialogBridge {

  /** Server-side handler for a specific button on one specific dialog instance. */
  @FunctionalInterface
  public interface ButtonHandler {
    void onClick(Map<String, Object> values);
  }

  private static final String PAPER_DIALOG = "io.papermc.paper.dialog.Dialog";
  private static final String PAPER_RESPONSE_VIEW = "io.papermc.paper.dialog.DialogResponseView";
  private static final String PAPER_DIALOG_BASE =
      "io.papermc.paper.registry.data.dialog.DialogBase";
  private static final String PAPER_AFTER_ACTION =
      "io.papermc.paper.registry.data.dialog.DialogBase$DialogAfterAction";
  private static final String PAPER_DIALOG_ENTRY_BUILDER =
      "io.papermc.paper.registry.data.dialog.DialogRegistryEntry$Builder";
  private static final String PAPER_ACTION_BUTTON =
      "io.papermc.paper.registry.data.dialog.ActionButton";
  private static final String PAPER_DIALOG_BODY =
      "io.papermc.paper.registry.data.dialog.body.DialogBody";
  private static final String PAPER_DIALOG_INPUT =
      "io.papermc.paper.registry.data.dialog.input.DialogInput";
  private static final String PAPER_MULTILINE =
      "io.papermc.paper.registry.data.dialog.input.TextDialogInput$MultilineOptions";
  private static final String PAPER_OPTION_ENTRY =
      "io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput$OptionEntry";
  private static final String PAPER_DIALOG_TYPE =
      "io.papermc.paper.registry.data.dialog.type.DialogType";
  private static final String PAPER_DIALOG_ACTION =
      "io.papermc.paper.registry.data.dialog.action.DialogAction";
  private static final String PAPER_DIALOG_CALLBACK =
      "io.papermc.paper.registry.data.dialog.action.DialogActionCallback";
  private static final String PAPER_REGISTRY_FACTORY =
      "io.papermc.paper.registry.RegistryBuilderFactory";

  private static final String ADVENTURE_COMPONENT = "net.kyori.adventure.text.Component";
  private static final String ADVENTURE_AUDIENCE = "net.kyori.adventure.audience.Audience";
  private static final String ADVENTURE_DIALOG_LIKE = "net.kyori.adventure.dialog.DialogLike";
  private static final String ADVENTURE_MINI_MESSAGE =
      "net.kyori.adventure.text.minimessage.MiniMessage";
  private static final String ADVENTURE_CLICK_OPTIONS =
      "net.kyori.adventure.text.event.ClickCallback$Options";
  private static final String ADVENTURE_CLICK_OPTIONS_BUILDER =
      "net.kyori.adventure.text.event.ClickCallback$Options$Builder";

  private final Logger logger;

  private final boolean available;
  private final String statusDetail;

  // Paper / Adventure types & methods (nullable when !available).
  private final Class<?> componentClass;
  private final Class<?> dialogLikeClass;
  private final Class<?> callbackInterface;
  private final Method createDialogMethod;
  private final Method emptyMethod;
  private final Method entryBaseMethod;
  private final Method entryTypeMethod;
  private final Method dialogBaseCreateMethod;
  private final Object afterCloseEnum;
  private final Method plainMessageMethod;
  private final Method actionButtonCreateMethod;
  private final Method dialogTypeNoticeMethod;
  private final Method dialogTypeNoticeNoArgMethod;
  private final Method dialogTypeMultiActionMethod;
  private final Method dialogInputTextMethod;
  private final Method dialogInputSingleOptionMethod;
  private final Method multilineCreateMethod;
  private final Method optionEntryCreateMethod;
  private final Method customClickMethod;
  private final Method optionsBuilderMethod;
  private final Method optionsUsesMethod;
  private final Method optionsLifetimeMethod;
  private final Method optionsBuildMethod;
  private final Object miniMessageInstance;
  private final Method miniMessageDeserialize;
  private final Method showDialogMethod;
  private final Method responseGetText;
  private final Method responseGetFloat;

  public NativeDialogBridge(Logger logger) {
    this.logger = logger != null ? logger : Logger.getLogger(NativeDialogBridge.class.getName());
    BridgeRefs refs;
    String failure = null;
    try {
      refs = new BridgeRefs();
    } catch (Throwable error) {
      refs = null;
      failure = error.getClass().getSimpleName() + ": " + safeMessage(error);
    }

    if (refs == null) {
      this.available = false;
      this.statusDetail = failure == null ? "unavailable" : failure;
      this.componentClass = null;
      this.dialogLikeClass = null;
      this.callbackInterface = null;
      this.createDialogMethod = null;
      this.emptyMethod = null;
      this.entryBaseMethod = null;
      this.entryTypeMethod = null;
      this.dialogBaseCreateMethod = null;
      this.afterCloseEnum = null;
      this.plainMessageMethod = null;
      this.actionButtonCreateMethod = null;
      this.dialogTypeNoticeMethod = null;
      this.dialogTypeNoticeNoArgMethod = null;
      this.dialogTypeMultiActionMethod = null;
      this.dialogInputTextMethod = null;
      this.dialogInputSingleOptionMethod = null;
      this.multilineCreateMethod = null;
      this.optionEntryCreateMethod = null;
      this.customClickMethod = null;
      this.optionsBuilderMethod = null;
      this.optionsUsesMethod = null;
      this.optionsLifetimeMethod = null;
      this.optionsBuildMethod = null;
      this.miniMessageInstance = null;
      this.miniMessageDeserialize = null;
      this.showDialogMethod = null;
      this.responseGetText = null;
      this.responseGetFloat = null;
    } else {
      this.available = true;
      this.statusDetail = "paper-dialog-api (Paper 1.21.7+)";
      this.componentClass = refs.componentClass;
      this.dialogLikeClass = refs.dialogLikeClass;
      this.callbackInterface = refs.callbackInterface;
      this.createDialogMethod = refs.createDialogMethod;
      this.emptyMethod = refs.emptyMethod;
      this.entryBaseMethod = refs.entryBaseMethod;
      this.entryTypeMethod = refs.entryTypeMethod;
      this.dialogBaseCreateMethod = refs.dialogBaseCreateMethod;
      this.afterCloseEnum = refs.afterCloseEnum;
      this.plainMessageMethod = refs.plainMessageMethod;
      this.actionButtonCreateMethod = refs.actionButtonCreateMethod;
      this.dialogTypeNoticeMethod = refs.dialogTypeNoticeMethod;
      this.dialogTypeNoticeNoArgMethod = refs.dialogTypeNoticeNoArgMethod;
      this.dialogTypeMultiActionMethod = refs.dialogTypeMultiActionMethod;
      this.dialogInputTextMethod = refs.dialogInputTextMethod;
      this.dialogInputSingleOptionMethod = refs.dialogInputSingleOptionMethod;
      this.multilineCreateMethod = refs.multilineCreateMethod;
      this.optionEntryCreateMethod = refs.optionEntryCreateMethod;
      this.customClickMethod = refs.customClickMethod;
      this.optionsBuilderMethod = refs.optionsBuilderMethod;
      this.optionsUsesMethod = refs.optionsUsesMethod;
      this.optionsLifetimeMethod = refs.optionsLifetimeMethod;
      this.optionsBuildMethod = refs.optionsBuildMethod;
      this.miniMessageInstance = refs.miniMessageInstance;
      this.miniMessageDeserialize = refs.miniMessageDeserialize;
      this.showDialogMethod = refs.showDialogMethod;
      this.responseGetText = refs.responseGetText;
      this.responseGetFloat = refs.responseGetFloat;
    }
  }

  /** True when Paper's native Dialog API classes are present on the server classloader. */
  public boolean available() {
    return available;
  }

  public String statusDetail() {
    return statusDetail;
  }

  /** Returns true when the server API exists and the client's protocol meets minProtocol. */
  public boolean supports(Player player, int minProtocol) {
    if (!available || player == null) {
      return false;
    }
    return NativeFormSupport.isClientProtocolCompatible(clientProtocol(player), minProtocol);
  }

  /**
   * Best-effort client protocol number: ViaVersion API first (accurate behind ViaVersion on proxies
   * or multi-version servers), then Paper's {@code getProtocolVersion()}. Returns -1 if unknown.
   */
  public int clientProtocol(Player player) {
    if (player == null) {
      return -1;
    }
    try {
      if (Bukkit.getPluginManager() != null
          && Bukkit.getPluginManager().isPluginEnabled("ViaVersion")) {
        Class<?> viaClass = Class.forName("com.viaversion.viaversion.api.Via");
        Object viaApi = viaClass.getMethod("getAPI").invoke(null);
        try {
          Object result =
              viaApi.getClass().getMethod("getPlayerVersion", Object.class).invoke(viaApi, player);
          if (result instanceof Number number) {
            return number.intValue();
          }
        } catch (NoSuchMethodException ignored) {
          Object result =
              viaApi.getClass()
                  .getMethod("getPlayerVersion", java.util.UUID.class)
                  .invoke(viaApi, player.getUniqueId());
          if (result instanceof Number number) {
            return number.intValue();
          }
        }
      }
    } catch (Throwable ignored) {
      // Fall through to Paper's own protocol accessor.
    }
    try {
      Object value = player.getClass().getMethod("getProtocolVersion").invoke(player);
      if (value instanceof Number number) {
        return number.intValue();
      }
    } catch (Throwable ignored) {
      // Unknown.
    }
    return -1;
  }

  /**
   * Builds and shows the native dialog to {@code player}. Must be called on the player's region or
   * main thread (callers use {@code taskScheduler().forPlayer}).
   *
   * @param spec pure dialog description
   * @param actions button id -> server-side handler; a button without an entry simply closes the
   *     dialog without running code (cancel / close)
   * @param settings runtime thresholds from config
   * @return true if the dialog packet was dispatched; false on any reflective failure
   */
  public boolean show(
      Player player,
      NativeFormSpec.DialogSpec spec,
      Map<String, ButtonHandler> actions,
      PluginConfig.NativeForms settings) {
    if (!available || player == null || spec == null || settings == null) {
      return false;
    }
    try {
      Map<String, ButtonHandler> safeActions =
          actions == null ? Map.of() : new LinkedHashMap<>(actions);

      List<Object> bodyList = new ArrayList<>();
      for (String line : spec.bodyLines()) {
        if (line != null && !line.isBlank()) {
          bodyList.add(plainMessageMethod.invoke(null, toComponent(line)));
        }
      }

      List<Object> inputList = new ArrayList<>();
      for (NativeFormSpec.InputSpec input : spec.inputs()) {
        inputList.add(buildInput(input));
      }

      Object base =
          dialogBaseCreateMethod.invoke(
              null,
              toComponent(spec.title()),
              null,
              spec.canCloseWithEscape(),
              false,
              afterCloseEnum,
              bodyList,
              inputList);

      Object clickOptions = buildClickOptions(settings);

      List<Object> buttonObjects = new ArrayList<>();
      for (NativeFormSpec.ButtonSpec button : spec.buttons()) {
        ButtonHandler handler = safeActions.get(button.id());
        buttonObjects.add(buildButton(button, spec.inputs(), handler, clickOptions));
      }

      Object exitButton =
          spec.exitButton() == null
              ? null
              : buildButton(spec.exitButton(), spec.inputs(), null, clickOptions);

      Object dialogType;
      switch (spec.kind()) {
        case NOTICE -> {
          if (buttonObjects.isEmpty()) {
            dialogType = dialogTypeNoticeNoArgMethod.invoke(null);
          } else {
            dialogType = dialogTypeNoticeMethod.invoke(null, buttonObjects.get(0));
          }
        }
        case MENU, FORM -> {
          List<Object> multiButtons =
              buttonObjects.isEmpty() && exitButton != null
                  ? List.of(exitButton)
                  : buttonObjects;
          if (multiButtons.isEmpty()) {
            dialogType = dialogTypeNoticeNoArgMethod.invoke(null);
          } else {
            dialogType =
                dialogTypeMultiActionMethod.invoke(
                    null, multiButtons, exitButton, spec.columns());
          }
        }
        default -> {
          return false;
        }
      }

      Object dialog =
          createDialogMethod.invoke(
              null,
              (Consumer<Object>)
                  factory -> {
                    try {
                      Object builder = emptyMethod.invoke(factory);
                      entryBaseMethod.invoke(builder, base);
                      entryTypeMethod.invoke(builder, dialogType);
                    } catch (Exception e) {
                      throw new IllegalStateException("dialog builder failed", e);
                    }
                  });

      if (dialog == null) {
        return false;
      }
      showDialogMethod.invoke(player, dialog);
      return true;
    } catch (Throwable error) {
      logger.warning(
          "[native-form] failed to build/show dialog: "
              + error.getClass().getSimpleName()
              + " "
              + safeMessage(error));
      return false;
    }
  }

  // -------------------------------------------------------------------
  // Internal reflection helpers
  // -------------------------------------------------------------------

  private Object buildClickOptions(PluginConfig.NativeForms settings) throws Exception {
    Object builder = optionsBuilderMethod.invoke(null);
    optionsUsesMethod.invoke(builder, settings.callbackMaxUses());
    optionsLifetimeMethod.invoke(
        builder, Duration.ofMinutes(settings.callbackLifetimeMinutes()));
    return optionsBuildMethod.invoke(builder);
  }

  private Object buildInput(NativeFormSpec.InputSpec input) throws Exception {
    return switch (input.kind()) {
      case TEXT ->
          dialogInputTextMethod.invoke(
              null,
              input.key(),
              input.width(),
              toComponent(input.label()),
              true,
              input.initial(),
              input.maxLength(),
              null);
      case MULTILINE_TEXT -> {
        Object multi =
            multilineCreateMethod.invoke(
                null, Integer.valueOf(input.maxLines()), input.height());
        yield dialogInputTextMethod.invoke(
            null,
            input.key(),
            input.width(),
            toComponent(input.label()),
            true,
            input.initial(),
            input.maxLength(),
            multi);
      }
      case SINGLE_OPTION -> {
        List<Object> entries = new ArrayList<>();
        boolean initialAssigned = false;
        for (NativeFormSpec.OptionSpec option : input.options()) {
          boolean initial = option.initial() && !initialAssigned;
          if (initial) {
            initialAssigned = true;
          }
          entries.add(
              optionEntryCreateMethod.invoke(
                  null, option.id(), toComponent(option.label()), initial));
        }
        yield dialogInputSingleOptionMethod.invoke(
            null,
            input.key(),
            input.width(),
            entries,
            toComponent(input.label()),
            true);
      }
    };
  }

  private Object buildButton(
      NativeFormSpec.ButtonSpec button,
      List<NativeFormSpec.InputSpec> inputs,
      ButtonHandler handler,
      Object clickOptions)
      throws Exception {
    Object action = null;
    if (handler != null) {
      List<NativeFormSpec.InputSpec> inputsCopy = List.copyOf(inputs);
      Object proxyCallback =
          Proxy.newProxyInstance(
              callbackInterface.getClassLoader(),
              new Class<?>[] {callbackInterface},
              new CallbackInvocationHandler(button.id(), inputsCopy, handler));
      action = customClickMethod.invoke(null, proxyCallback, clickOptions);
    }
    Object tooltip =
        button.tooltip().isBlank() ? null : toComponent(button.tooltip());
    return actionButtonCreateMethod.invoke(
        null, toComponent(button.label()), tooltip, button.width(), action);
  }

  private Map<String, Object> readValues(Object view, List<NativeFormSpec.InputSpec> inputs) {
    Map<String, Object> values = new LinkedHashMap<>();
    if (view == null) {
      return values;
    }
    for (NativeFormSpec.InputSpec input : inputs) {
      try {
        if (input.kind() == NativeFormSpec.InputKind.SINGLE_OPTION) {
          Object raw = responseGetText.invoke(view, input.key());
          if (raw == null) {
            Object numeric = responseGetFloat.invoke(view, input.key());
            if (numeric instanceof Number number) {
              int idx = Math.round(number.floatValue());
              if (idx >= 0 && idx < input.options().size()) {
                raw = input.options().get(idx).id();
              }
            }
          }
          values.put(input.key(), raw == null ? "" : String.valueOf(raw));
        } else {
          Object raw = responseGetText.invoke(view, input.key());
          values.put(input.key(), raw == null ? "" : String.valueOf(raw));
        }
      } catch (Throwable ignored) {
        values.put(input.key(), "");
      }
    }
    return values;
  }

  private Object toComponent(String miniMessageText) throws Exception {
    return miniMessageDeserialize.invoke(miniMessageInstance, miniMessageText == null ? "" : miniMessageText);
  }

  private static String safeMessage(Throwable error) {
    String message = error.getMessage();
    return message == null ? "" : message;
  }

  /** Inner InvocationHandler for a button's DialogActionCallback proxy. */
  private final class CallbackInvocationHandler implements InvocationHandler {
    private final String buttonId;
    private final List<NativeFormSpec.InputSpec> inputs;
    private final ButtonHandler handler;

    CallbackInvocationHandler(
        String buttonId, List<NativeFormSpec.InputSpec> inputs, ButtonHandler handler) {
      this.buttonId = buttonId;
      this.inputs = inputs;
      this.handler = handler;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
      String name = method.getName();
      switch (name) {
        case "toString":
          return "ReportDeskDialogCallback[" + buttonId + "]";
        case "hashCode":
          return System.identityHashCode(proxy);
        case "equals":
          return proxy == (args == null || args.length == 0 ? null : args[0]);
        default:
          break;
      }
      if ("accept".equals(name)) {
        Map<String, Object> values =
            args != null && args.length >= 1 ? readValues(args[0], inputs) : Map.of();
        try {
          handler.onClick(values);
        } catch (Throwable error) {
          logger.warning(
              "[native-form] button callback '"
                  + buttonId
                  + "' failed: "
                  + error.getClass().getSimpleName()
                  + " "
                  + safeMessage(error));
        }
      }
      return null;
    }
  }

  /** Holder that resolves all reflected types/methods once; constructor throws on any miss. */
  private static final class BridgeRefs {
    final Class<?> componentClass;
    final Class<?> dialogLikeClass;
    final Class<?> dialogClass;
    final Class<?> dialogBaseClass;
    final Class<?> afterActionClass;
    final Class<?> entryBuilderClass;
    final Class<?> actionButtonClass;
    final Class<?> dialogBodyClass;
    final Class<?> dialogInputClass;
    final Class<?> multilineClass;
    final Class<?> optionEntryClass;
    final Class<?> dialogTypeClass;
    final Class<?> dialogActionClass;
    final Class<?> callbackInterface;
    final Class<?> registryFactoryClass;
    final Class<?> clickOptionsClass;
    final Class<?> clickOptionsBuilderClass;
    final Class<?> audienceClass;
    final Class<?> miniMessageClass;
    final Class<?> responseViewClass;

    final Method createDialogMethod;
    final Method emptyMethod;
    final Method entryBaseMethod;
    final Method entryTypeMethod;
    final Method dialogBaseCreateMethod;
    final Object afterCloseEnum;
    final Method plainMessageMethod;
    final Method actionButtonCreateMethod;
    final Method dialogTypeNoticeMethod;
    final Method dialogTypeNoticeNoArgMethod;
    final Method dialogTypeMultiActionMethod;
    final Method dialogInputTextMethod;
    final Method dialogInputSingleOptionMethod;
    final Method multilineCreateMethod;
    final Method optionEntryCreateMethod;
    final Method customClickMethod;
    final Method optionsBuilderMethod;
    final Method optionsUsesMethod;
    final Method optionsLifetimeMethod;
    final Method optionsBuildMethod;
    final Object miniMessageInstance;
    final Method miniMessageDeserialize;
    final Method showDialogMethod;
    final Method responseGetText;
    final Method responseGetFloat;

    BridgeRefs() throws Exception {
      componentClass = Class.forName(ADVENTURE_COMPONENT);
      dialogLikeClass = Class.forName(ADVENTURE_DIALOG_LIKE);
      dialogClass = Class.forName(PAPER_DIALOG);
      dialogBaseClass = Class.forName(PAPER_DIALOG_BASE);
      afterActionClass = Class.forName(PAPER_AFTER_ACTION);
      entryBuilderClass = Class.forName(PAPER_DIALOG_ENTRY_BUILDER);
      actionButtonClass = Class.forName(PAPER_ACTION_BUTTON);
      dialogBodyClass = Class.forName(PAPER_DIALOG_BODY);
      dialogInputClass = Class.forName(PAPER_DIALOG_INPUT);
      multilineClass = Class.forName(PAPER_MULTILINE);
      optionEntryClass = Class.forName(PAPER_OPTION_ENTRY);
      dialogTypeClass = Class.forName(PAPER_DIALOG_TYPE);
      dialogActionClass = Class.forName(PAPER_DIALOG_ACTION);
      callbackInterface = Class.forName(PAPER_DIALOG_CALLBACK);
      registryFactoryClass = Class.forName(PAPER_REGISTRY_FACTORY);
      clickOptionsClass = Class.forName(ADVENTURE_CLICK_OPTIONS);
      clickOptionsBuilderClass = Class.forName(ADVENTURE_CLICK_OPTIONS_BUILDER);
      audienceClass = Class.forName(ADVENTURE_AUDIENCE);
      miniMessageClass = Class.forName(ADVENTURE_MINI_MESSAGE);
      responseViewClass = Class.forName(PAPER_RESPONSE_VIEW);

      createDialogMethod = dialogClass.getMethod("create", Consumer.class);
      emptyMethod = registryFactoryClass.getMethod("empty");
      entryBaseMethod = entryBuilderClass.getMethod("base", dialogBaseClass);
      entryTypeMethod = entryBuilderClass.getMethod("type", dialogTypeClass);
      dialogBaseCreateMethod =
          dialogBaseClass.getMethod(
              "create",
              componentClass,
              componentClass,
              boolean.class,
              boolean.class,
              afterActionClass,
              List.class,
              List.class);
      afterCloseEnum =
          afterActionClass.getMethod("valueOf", String.class).invoke(null, "CLOSE");
      plainMessageMethod = dialogBodyClass.getMethod("plainMessage", componentClass);
      actionButtonCreateMethod =
          actionButtonClass.getMethod(
              "create", componentClass, componentClass, int.class, dialogActionClass);
      dialogTypeNoticeMethod = dialogTypeClass.getMethod("notice", actionButtonClass);
      dialogTypeNoticeNoArgMethod = dialogTypeClass.getMethod("notice");
      dialogTypeMultiActionMethod =
          dialogTypeClass.getMethod("multiAction", List.class, actionButtonClass, int.class);
      dialogInputTextMethod =
          dialogInputClass.getMethod(
              "text",
              String.class,
              int.class,
              componentClass,
              boolean.class,
              String.class,
              int.class,
              multilineClass);
      dialogInputSingleOptionMethod =
          dialogInputClass.getMethod(
              "singleOption", String.class, int.class, List.class, componentClass, boolean.class);
      multilineCreateMethod = multilineClass.getMethod("create", Integer.class, Integer.class);
      optionEntryCreateMethod =
          optionEntryClass.getMethod("create", String.class, componentClass, boolean.class);
      customClickMethod =
          dialogActionClass.getMethod("customClick", callbackInterface, clickOptionsClass);
      optionsBuilderMethod = clickOptionsClass.getMethod("builder");
      optionsUsesMethod = clickOptionsBuilderClass.getMethod("uses", int.class);
      optionsLifetimeMethod =
          clickOptionsBuilderClass.getMethod("lifetime", TemporalAmount.class);
      optionsBuildMethod = findBuildMethod(clickOptionsBuilderClass);
      miniMessageInstance = miniMessageClass.getMethod("miniMessage").invoke(null);
      miniMessageDeserialize = findDeserializeMethod(miniMessageClass);
      showDialogMethod = audienceClass.getMethod("showDialog", dialogLikeClass);
      responseGetText = responseViewClass.getMethod("getText", String.class);
      responseGetFloat = responseViewClass.getMethod("getFloat", String.class);
    }

    private static Method findBuildMethod(Class<?> builderClass) throws Exception {
      try {
        return builderClass.getMethod("build");
      } catch (NoSuchMethodException missing) {
        return Class.forName("net.kyori.adventure.builder.AbstractBuilder").getMethod("build");
      }
    }

    private static Method findDeserializeMethod(Class<?> mmClass) throws NoSuchMethodException {
      try {
        return mmClass.getMethod("deserialize", String.class);
      } catch (NoSuchMethodException missing) {
        for (Method candidate : mmClass.getMethods()) {
          if ("deserialize".equals(candidate.getName())
              && candidate.getParameterCount() == 1
              && (candidate.getParameterTypes()[0] == String.class
                  || candidate.getParameterTypes()[0] == Object.class)) {
            return candidate;
          }
        }
        throw new NoSuchMethodException("MiniMessage.deserialize(String)");
      }
    }
  }
}
