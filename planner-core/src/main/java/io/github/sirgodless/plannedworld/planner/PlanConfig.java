package io.github.sirgodless.plannedworld.planner;

/**
 * Alle Einstellungen des Planers. Gleicher Seed plus gleiche Einstellungen ergibt denselben Plan.
 *
 * <p>Alle Laengen sind in Bloecken (1 Block = 1 Meter). Die Startwerte sind Vorschlaege (Spec, "Offene Entscheidungen") und werden am Viewer korrigiert.
 * Der Terrain-Massstab skaliert nur die Natur (Gebirge, Fluesse, Seen, Klimazonen), nicht Strassen, Bruecken und Siedlungsabstand.
 *
 * @param seed                    Seed der Welt
 * @param worldSizeBlocks         Kantenlaenge der Welt in Bloecken
 * @param gridSize                Zellen pro Seite von Stufe A (Spec: immer 2048)
 * @param terrainScale            Terrain-Massstab, Standard 1,0
 * @param seaLevel                Meeresspiegel (Y)
 * @param maxHeightY              hoechster Y-Wert, den das Gelaende erreichen darf
 * @param maxMountainHeight       Gebirgshoehe ueber dem Land bei Massstab 1,0
 * @param continentSizeBlocks     Groessenordnung der Kontinente
 * @param mountainRangeSizeBlocks Groessenordnung der Gebirgszuege
 * @param hillSizeBlocks          Groessenordnung der Huegel
 * @param climateZoneBlocks       Abstand vom Aequator zum Pol
 * @param coastMarginBlocks       Breite des Meeres am Weltrand
 * @param riverSourceAreaBlocks2  Einzugsgebiet (gewichtet mit Niederschlag), ab dem ein Fluss beginnt
 * @param minRiverWidth           Mindestbreite eines Flusses (auch bei kleinem Massstab)
 * @param maxRiverWidth           groesste Flussbreite
 * @param riverWidthPerSqrtKm2    Breitenzuwachs pro Wurzel aus Einzugsgebiet in km2
 * @param lakeMinDepth            Mindesttiefe einer Senke, damit ein See entsteht
 * @param lakeMinAreaBlocks2      Mindestflaeche eines Sees
 * @param settlementSpacingBlocks Mindestabstand zwischen Siedlungen (haengt nicht am Massstab)
 * @param maxSettlementSlope      groesste Hangneigung (Anstieg je Block) an einem Siedlungsplatz
 * @param roadWidth               Strassenbreite (fest)
 * @param maxRoadGrade            groesste Strassensteigung (Anstieg je Block), darueber ist die Zelle gesperrt
 * @param bridgeCostFactor        Zusatzkosten der Pfadsuche je Block Spannweite einer Querung
 * @param fordMaxSpan             bis zu dieser Spannweite eine Furt
 * @param simpleBridgeMaxSpan     bis zu dieser Spannweite eine einfache Bruecke, darueber eine Bogenbruecke
 * @param continentDensity        Wahrscheinlichkeit, dass ein Feld des Kontinentrasters einen Kontinent enthaelt (0 bis 1)
 * @param islandDensity           Menge der Inseln (0 = keine, 1 = viele)
 * @param lakeAmount              Menge der Seen: skaliert Mindesttiefe und Mindestflaeche (0 = keine Seen, 1 = Grundwerte, mehr = mehr Seen)
 * @param riverDensity            Dichte der Fluesse: skaliert die Quellflaeche (0 = keine Fluesse, 1 = Grundwert, mehr = mehr Fluesse)
 * @param bridgeBaseCost          feste Kosten der Pfadsuche je Flussquerung in Blockaequivalenten (zusaetzlich zur Spannweite)
 * @param minCrossingDistance     Mindestabstand zwischen zwei Querungen derselben Strasse in Bloecken (bei weniger wird neu geplant)
 * @param meanderAmplitudeWidths  seitliche Auslenkung der Fluesse in Flussbreiten (0 = keine Maeander)
 * @param meanderWavelengthWidths Wellenlaenge der Maeander in Flussbreiten
 */
public record PlanConfig(
		long seed,
		int worldSizeBlocks,
		int gridSize,
		double terrainScale,
		int seaLevel,
		int maxHeightY,
		double maxMountainHeight,
		double continentSizeBlocks,
		double mountainRangeSizeBlocks,
		double hillSizeBlocks,
		double climateZoneBlocks,
		double coastMarginBlocks,
		double riverSourceAreaBlocks2,
		double minRiverWidth,
		double maxRiverWidth,
		double riverWidthPerSqrtKm2,
		double lakeMinDepth,
		double lakeMinAreaBlocks2,
		double settlementSpacingBlocks,
		double maxSettlementSlope,
		double roadWidth,
		double maxRoadGrade,
		double bridgeCostFactor,
		double fordMaxSpan,
		double simpleBridgeMaxSpan,
		double meanderAmplitudeWidths,
		double meanderWavelengthWidths,
		double continentDensity,
		double islandDensity,
		double lakeAmount,
		double riverDensity,
		double bridgeBaseCost,
		double minCrossingDistance
) {

	public PlanConfig {
		if (worldSizeBlocks < 512) {
			throw new IllegalArgumentException("Weltgroesse mindestens 512 Bloecke");
		}
		if (gridSize < 32) {
			throw new IllegalArgumentException("gridSize mindestens 32");
		}
		if ((long) gridSize * gridSize > Integer.MAX_VALUE / 2) {
			throw new IllegalArgumentException("gridSize zu gross fuer ein Java-Array, hier braucht es Kacheln");
		}
		if (terrainScale <= 0) {
			throw new IllegalArgumentException("terrainScale muss positiv sein");
		}
	}

	/** Startwerte fuer Massstab 1,0. */
	public static PlanConfig defaults(long seed, int worldSizeBlocks) {
		return new PlanConfig(
				seed, worldSizeBlocks, 2048, 1.0,
				63, 320, 150.0,
				5200.0, 900.0, 260.0, 6000.0,
				Math.min(0.07 * worldSizeBlocks, 1500.0),
				50_000.0, 6.0, 48.0, 6.0,
				3.5, 8000.0,
				2500.0, 0.22,
				5.0, 0.55, 8.0, 10.0, 48.0,
				3.5, 11.0,
				1.0, 1.0,
				0.4, 1.0, 200.0, 200.0);
	}

	/** Blocks pro Zelle von Stufe A. */
	public double cellSizeBlocks() {
		return (double) worldSizeBlocks / gridSize;
	}

	public PlanConfig withSeed(long newSeed) {
		return new PlanConfig(newSeed, worldSizeBlocks, gridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity, lakeAmount, riverDensity, bridgeBaseCost, minCrossingDistance);
	}

	public PlanConfig withGridSize(int newGridSize) {
		return new PlanConfig(seed, worldSizeBlocks, newGridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity, lakeAmount, riverDensity, bridgeBaseCost, minCrossingDistance);
	}

	public PlanConfig withTerrainScale(double newScale) {
		return new PlanConfig(seed, worldSizeBlocks, gridSize, newScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity, lakeAmount, riverDensity, bridgeBaseCost, minCrossingDistance);
	}

	public PlanConfig withSettlementSpacing(double blocks) {
		return new PlanConfig(seed, worldSizeBlocks, gridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, blocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity, lakeAmount, riverDensity, bridgeBaseCost, minCrossingDistance);
	}

	public PlanConfig withRiverSourceArea(double blocks2) {
		return new PlanConfig(seed, worldSizeBlocks, gridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, blocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity, lakeAmount, riverDensity, bridgeBaseCost, minCrossingDistance);
	}

	public PlanConfig withLakes(double minDepth, double minAreaBlocks2) {
		return new PlanConfig(seed, worldSizeBlocks, gridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, minDepth, minAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity, lakeAmount, riverDensity, bridgeBaseCost, minCrossingDistance);
	}

	public PlanConfig withLandmass(double continentSizeBlocks, double continentDensity, double islandDensity) {
		return new PlanConfig(seed, worldSizeBlocks, gridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity, lakeAmount, riverDensity, bridgeBaseCost, minCrossingDistance);
	}

	/** Wassermenge: Seen und Fluesse. 0 schaltet sie ab, 1 sind die Grundwerte, mehr gibt mehr Wasser. */
	public PlanConfig withWater(double newLakeAmount, double newRiverDensity) {
		return new PlanConfig(seed, worldSizeBlocks, gridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity,
				newLakeAmount, newRiverDensity, bridgeBaseCost, minCrossingDistance);
	}

	/** Kosten der Querungen: fester Grundbetrag je Querung und Mindestabstand zwischen zwei Querungen einer Strasse. */
	public PlanConfig withBridges(double newBaseCost, double newMinDistance) {
		return new PlanConfig(seed, worldSizeBlocks, gridSize, terrainScale, seaLevel, maxHeightY, maxMountainHeight, continentSizeBlocks,
				mountainRangeSizeBlocks, hillSizeBlocks, climateZoneBlocks, coastMarginBlocks, riverSourceAreaBlocks2, minRiverWidth, maxRiverWidth,
				riverWidthPerSqrtKm2, lakeMinDepth, lakeMinAreaBlocks2, settlementSpacingBlocks, maxSettlementSlope, roadWidth, maxRoadGrade,
				bridgeCostFactor, fordMaxSpan, simpleBridgeMaxSpan, meanderAmplitudeWidths, meanderWavelengthWidths, continentDensity, islandDensity,
				lakeAmount, riverDensity, newBaseCost, newMinDistance);
	}
}
