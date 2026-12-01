package io.github.sirgodless.plannedworld.planner;

import io.github.sirgodless.plannedworld.planner.render.PlanRenderer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.imageio.ImageIO;

/**
 * Kommandozeile: erzeugt den Plan und schreibt eine Karte als PNG.
 *
 * <pre>
 * --seed N        Seed (Standard 1)
 * --world N       Weltgroesse in Bloecken (Standard 8192)
 * --size N        Zellen pro Seite (Standard 2048)
 * --scale X       Terrain-Massstab (Standard 1.0)
 * --spacing N     Siedlungsabstand in Bloecken (Standard 2500, die Anzahl waechst ungefaehr mit 1 / Abstand^2)
 * --pixels N      Bildgroesse (Standard = Zellen)
 * --crop X,Y,S    Ausschnitt des Bildes in Pixeln (linke obere Ecke und Kantenlaenge), zum Heranzoomen
 * --sheet A,B,C   Kontaktbogen: mehrere Seeds nebeneinander in einem Bild (zum Vergleichen der Variation)
 * --continents N,D,I  Landmasse: Kontinentgroesse in Bloecken, Kontinentdichte (0 bis 1), Inseldichte (0 bis 1)
 * --lakes X        Menge der Seen (0 = keine, 1 = Grundwerte, Standard 0.4)
 * --rivers X       Dichte der Fluesse (0 = keine, 1 = Grundwert, Standard 1.0)
 * --water X        setzt Seen und Fluesse gemeinsam
 * --bridge-cost B,D  feste Kosten je Querung und Mindestabstand zwischen Querungen in Bloecken (Standard 200,200)
 * --out FILE      Ausgabedatei (Standard plan.png)
 * --verify        Plan zweimal berechnen und Pruefsumme und PNG vergleichen
 * </pre>
 */
public final class PlanCli {

	private PlanCli() {
	}

	public static void main(String[] args) throws Exception {
		long seed = 1;
		int world = 8192;
		int size = 2048;
		double scale = 1.0;
		double spacing = -1;
		double riverSource = -1;
		double lakeDepth = -1;
		double lakeArea = -1;
		int pixels = 0;
		String out = "plan.png";
		int[] crop = null;
		long[] sheet = null;
		double lakes = -1;
		double rivers = -1;
		double[] bridge = null;
		double[] land = null;
		boolean verify = false;
		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--seed" -> seed = Long.parseLong(args[++i]);
				case "--world" -> world = Integer.parseInt(args[++i]);
				case "--size" -> size = Integer.parseInt(args[++i]);
				case "--scale" -> scale = Double.parseDouble(args[++i]);
				case "--spacing" -> spacing = Double.parseDouble(args[++i]);
				case "--river-source" -> riverSource = Double.parseDouble(args[++i]);
				case "--lake-depth" -> lakeDepth = Double.parseDouble(args[++i]);
				case "--lake-area" -> lakeArea = Double.parseDouble(args[++i]);
				case "--pixels" -> pixels = Integer.parseInt(args[++i]);
				case "--sheet" -> {
					String[] parts = args[++i].split(",");
					sheet = new long[parts.length];
					for (int k = 0; k < parts.length; k++) {
						sheet[k] = Long.parseLong(parts[k]);
					}
				}
				case "--continents" -> {
					String[] parts = args[++i].split(",");
					land = new double[] {Double.parseDouble(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2])};
				}
				case "--lakes" -> lakes = Double.parseDouble(args[++i]);
				case "--rivers" -> rivers = Double.parseDouble(args[++i]);
				case "--water" -> {
					lakes = Double.parseDouble(args[++i]);
					rivers = lakes;
				}
				case "--bridge-cost" -> {
					String[] parts = args[++i].split(",");
					bridge = new double[] {Double.parseDouble(parts[0]), Double.parseDouble(parts[1])};
				}
				case "--out" -> out = args[++i];
				case "--crop" -> {
					String[] parts = args[++i].split(",");
					crop = new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
				}
				case "--verify" -> verify = true;
				default -> throw new IllegalArgumentException("Unbekanntes Argument: " + args[i]);
			}
		}
		PlanConfig cfg = PlanConfig.defaults(seed, world).withGridSize(size).withTerrainScale(scale);
		if (spacing > 0) {
			cfg = cfg.withSettlementSpacing(spacing);
		}
		if (riverSource > 0) {
			cfg = cfg.withRiverSourceArea(riverSource);
		}
		if (lakeDepth > 0 || lakeArea > 0) {
			cfg = cfg.withLakes(lakeDepth > 0 ? lakeDepth : cfg.lakeMinDepth(), lakeArea > 0 ? lakeArea : cfg.lakeMinAreaBlocks2());
		}
		if (lakes >= 0 || rivers >= 0) {
			cfg = cfg.withWater(lakes >= 0 ? lakes : cfg.lakeAmount(), rivers >= 0 ? rivers : cfg.riverDensity());
		}
		if (bridge != null) {
			cfg = cfg.withBridges(bridge[0], bridge[1]);
		}
		if (land != null) {
			cfg = cfg.withLandmass(land[0], land[1], land[2]);
		}
		if (sheet != null) {
			writeSheet(cfg, sheet, pixels > 0 ? pixels : 400, out);
			return;
		}
		System.out.printf("Seed %d, Welt %d Bloecke, %d x %d Zellen (%.2f Bloecke je Zelle), Massstab %.2f%n", seed, world, size, size, cfg.cellSizeBlocks(), scale);
		long t0 = System.nanoTime();
		Plan plan = Planner.plan(cfg, BiomeTable.defaults(), System.out::println);
		long ms = (System.nanoTime() - t0) / 1_000_000;
		System.out.printf("Plan fertig in %d ms. Pruefsumme %s%n", ms, plan.checksum());
		System.out.println(plan.stats());
		BufferedImage image = PlanRenderer.render(plan, pixels);
		if (crop != null) {
			image = image.getSubimage(crop[0], crop[1], Math.min(crop[2], image.getWidth() - crop[0]), Math.min(crop[2], image.getHeight() - crop[1]));
		}
		byte[] png = toPng(image);
		Files.write(Path.of(out), png);
		System.out.printf("PNG: %s (%,d Bytes, SHA-256 %s)%n", out, png.length, sha(png));
		if (verify) {
			Plan again = Planner.plan(cfg);
			byte[] png2 = toPng(PlanRenderer.render(again, pixels));
			boolean sameSum = plan.checksum().equals(again.checksum());
			boolean samePng = java.util.Arrays.equals(png, png2);
			System.out.printf("Zweiter Lauf: Pruefsumme gleich: %s, PNG gleich: %s%n", sameSum, samePng);
			if (!sameSum || !samePng) {
				System.exit(1);
			}
		}
	}

	private static void writeSheet(PlanConfig base, long[] seeds, int pixels, String out) throws IOException {
		int cols = (int) Math.ceil(Math.sqrt(seeds.length));
		int rows = (int) Math.ceil((double) seeds.length / cols);
		int gap = 6;
		BufferedImage sheet = new BufferedImage(cols * pixels + (cols + 1) * gap, rows * pixels + (rows + 1) * gap, BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = sheet.createGraphics();
		g.setColor(java.awt.Color.WHITE);
		g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
		for (int i = 0; i < seeds.length; i++) {
			Plan plan = Planner.plan(base.withSeed(seeds[i]));
			System.out.printf("Seed %d: %s%n", seeds[i], plan.stats());
			g.drawImage(PlanRenderer.render(plan, pixels), gap + (i % cols) * (pixels + gap), gap + (i / cols) * (pixels + gap), null);
		}
		g.dispose();
		ImageIO.write(sheet, "png", new java.io.File(out));
	}

	static byte[] toPng(BufferedImage img) throws IOException {
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		ImageIO.write(img, "png", bos);
		return bos.toByteArray();
	}

	private static String sha(byte[] data) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
	}
}
