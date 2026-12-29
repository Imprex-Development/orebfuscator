package dev.imprex.orebfuscator;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.imprex.orebfuscator.logging.OfcLogger;
import dev.imprex.orebfuscator.util.PermissionHelper;

import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.injection.struct.InjectorGroupInfo;

public class OrebfuscatorCommand {

  private static final Logger LOGGER = LoggerFactory.getLogger(OrebfuscatorCommand.class);

  private static LiteralArgumentBuilder<CommandSourceStack> literal(String name) {
    return Commands.literal(name);
  }

  public static LiteralArgumentBuilder<CommandSourceStack> create(Supplier<Orebfuscator> orebfuscator) {
    var command = new OrebfuscatorCommand(orebfuscator);

    var requirement = PermissionPredicates.<CommandSourceStack>custom(
        context -> PermissionHelper.has(context, PermissionRequirements.ADMIN),
        false);

    return literal("orebfuscator").requires(requirement)
        .then(literal("debug").executes(command::executeDebug))
        .then(literal("dump").executes(command::executeDump)).executes(command::execute);
  }

  private final Supplier<Orebfuscator> orebfuscator;

  public OrebfuscatorCommand(Supplier<Orebfuscator> orebfuscator) {
    this.orebfuscator = orebfuscator;
  }

  private int execute(@NotNull CommandContext<CommandSourceStack> context) {
    var source = context.getSource();
    var orebfuscator = this.orebfuscator.get();

    source.sendSystemMessage(Component.literal("You are using " + orebfuscator.toString()));
    try {

      source.sendSystemMessage(Component.literal(orebfuscator.statisticsRegistry().format()));
    } catch (Exception e) {
      OfcLogger.error(e);
    }

    return Command.SINGLE_SUCCESS;
  }

  private int executeDebug(@NotNull CommandContext<CommandSourceStack> context) {
    var orebfuscator = this.orebfuscator.get();
    try {
      String debug = "\n\n\n\n" + orebfuscator.statisticsRegistry().debug();
      context.getSource().sendSystemMessage(Component.literal(debug));
    } catch (Exception e) {
      OfcLogger.error(e);
    }

    return Command.SINGLE_SUCCESS;
  }

  private int executeDump(@NotNull CommandContext<CommandSourceStack> context) {
    var dumpFile = new OrebfuscatorDumpFile(this.orebfuscator.get());

    Path path = dumpFile.write();
    context.getSource().sendSystemMessage(Component.literal("Dump file created at: " + path));

    return Command.SINGLE_SUCCESS;
  }
}
