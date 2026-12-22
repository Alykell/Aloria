package fr.alykell.aloria.hud.module;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.Stats;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Les modules texte simples. */
public final class Modules {
	private Modules() {
	}

	public static List<HudModule> all() {
		return List.of(
			new Fps(),
			new Cps(),
			new Coordinates(),
			new Speed(),
			new Reach(),
			new Clock(),
			new GameClockModule(),
			new KeystrokesModule(),
			new ArmorModule(),
			new EffectsModule(),
			new LookModule(),
			new ExplosionModule(),
			new GameElementModule.Scoreboard(),
			new GameElementModule.Chat(),
			new GameElementModule.BossBars()
		);
	}

	static final class Fps extends TextModule {
		Fps() {
			super("fps");
		}

		@Override
		public ModuleSettings defaults() {
			return new ModuleSettings(true, 1f, 0f);
		}

		@Override
		protected List<Line> lines(Minecraft mc, boolean preview) {
			return List.of(new Line("FPS", String.valueOf(mc.getFps())));
		}
	}

	static final class Cps extends TextModule {
		Cps() {
			super("cps");
		}

		@Override
		public String category() {
			return "pvp";
		}

		@Override
		public ModuleSettings defaults() {
			return new ModuleSettings(false, 1f, 0.085f);
		}

		@Override
		protected List<Line> lines(Minecraft mc, boolean preview) {
			return List.of(new Line("CPS", Stats.leftCps() + " | " + Stats.rightCps()));
		}
	}

	static final class Coordinates extends TextModule {
		Coordinates() {
			super("coords");
		}

		@Override
		public ModuleSettings defaults() {
			return new ModuleSettings(false, 0f, 0f);
		}

		private static String facing(Direction direction) {
			return switch (direction) {
				case NORTH -> Tr.tr("coords.north");
				case SOUTH -> Tr.tr("coords.south");
				case EAST -> Tr.tr("coords.east");
				case WEST -> Tr.tr("coords.west");
				default -> direction.getName();
			};
		}

		/** Nom du biome dans la langue du jeu (« Plaines »), ou son identifiant pour un biome de mod sans traduction */
		private static String biome(Minecraft mc, LocalPlayer p) {
			return mc.level.getBiome(p.blockPosition()).unwrapKey().map(key -> {
				//#if MC >= 12111
				var id = key.identifier();
				//#else
				//$$ var id = key.location();
				//#endif
				return Component.translatable("biome." + id.getNamespace() + "." + id.getPath()).getString();
			}).orElse("?");
		}

		@Override
		protected List<Line> lines(Minecraft mc, boolean preview) {
			LocalPlayer p = mc.player;
			boolean showBiome = AloriaHud.config().get(this).showBiome;
			List<Line> lines = new ArrayList<>();
			if (p == null || mc.level == null) {
				lines.addAll(List.of(new Line("X", "128.5"), new Line("Y", "64"), new Line("Z", "-256.5"), new Line(Tr.tr("coords.facing"), Tr.tr("coords.north"))));
				if (showBiome) lines.add(new Line(Tr.tr("coords.biome"), Tr.tr("coords.biomeExample")));
				return lines;
			}
			lines.add(new Line("X", String.format(Locale.ROOT, "%.1f", p.getX())));
			lines.add(new Line("Y", String.valueOf(p.blockPosition().getY())));
			lines.add(new Line("Z", String.format(Locale.ROOT, "%.1f", p.getZ())));
			lines.add(new Line(Tr.tr("coords.facing"), facing(p.getDirection())));
			if (showBiome) lines.add(new Line(Tr.tr("coords.biome"), biome(mc, p)));
			return lines;
		}
	}

	static final class Speed extends TextModule {
		Speed() {
			super("speed");
		}

		@Override
		public ModuleSettings defaults() {
			return new ModuleSettings(false, 0f, 0.16f);
		}

		@Override
		protected List<Line> lines(Minecraft mc, boolean preview) {
			return List.of(new Line(Tr.tr("module.speed"), Tr.tr("speed.value", String.format(Locale.ROOT, "%.2f", Stats.speed()))));
		}
	}

	/** Distance du dernier coup porté (ex. « 3.20 blocs ») */
	static final class Reach extends TextModule {
		Reach() {
			super("reach");
		}

		@Override
		public String category() {
			return "pvp";
		}

		@Override
		public ModuleSettings defaults() {
			return new ModuleSettings(false, 1f, 0.17f);
		}

		@Override
		protected List<Line> lines(Minecraft mc, boolean preview) {
			double reach = Stats.reach();
			if (reach < 0 && preview) reach = 3.2;
			return List.of(new Line(Tr.tr("module.reach"), reach < 0 ? "—" : Tr.tr("reach.value", String.format(Locale.ROOT, "%.2f", reach))));
		}
	}

	static final class Clock extends TextModule {
		private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("HH:mm");

		Clock() {
			super("clock");
		}

		@Override
		public ModuleSettings defaults() {
			// Sous « Heure du jeu » : Reach occupe déjà la place 0.17
			return new ModuleSettings(false, 1f, 0.29f);
		}

		@Override
		protected List<Line> lines(Minecraft mc, boolean preview) {
			return List.of(new Line("", LocalTime.now().format(FORMAT)));
		}
	}
}
