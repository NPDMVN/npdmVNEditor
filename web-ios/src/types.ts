export type AppLang = "vi" | "en";
export type ThemeMode = "dark" | "light";
export type ActiveTab = "quick" | "advanced" | "guide";
export type PresetKind = "no_iap" | "cloud" | "max" | "custom";

export type ArchiveKind = "standardZip" | "imazingApp" | "looseFiles";
export type IosEdition = "global" | "vietnam" | "unknown";
export type VersionStatus = "supported" | "unsupported" | "unknown";

export interface IosPlistSummary {
  format: "binary" | "xml";
  totalKeys: number;
  bundleIdHint?: string | null;
  configBranch?: string | null;
  configVersion?: string | null;
  activeUidHint?: string | null;
  observedUids: string[];
  isModernRijEnabled: boolean;
  modernRijEnabledUids: string[];
  modernRijDisabledUids: string[];
}

export interface IosTargets {
  gameFile?: string | null;
  plistFile?: string | null;
  itemFile?: string | null;
  weaponEvolutionFile?: string | null;
  statisticFile?: string | null;
  seasonFile?: string | null;
  escapeSeasonFile?: string | null;
  monsriseFile?: string | null;
  miscFile?: string | null;
}

export interface ArchiveEntryInfo {
  path: string;
  name: string;
  sizeBytes: number;
  codec: string;
  label: string;
  isPlist: boolean;
  isEditableJson: boolean;
}

export interface IosInspectionResult {
  archiveKind: ArchiveKind;
  originalFileName: string;
  edition: IosEdition;
  bundleId?: string | null;
  isExperimentalEdition: boolean;
  gameVersion?: string | null;
  versionStatus: VersionStatus;
  canQuickPatch: boolean;
  canPatchGameData: boolean;
  blockingReasonVi?: string | null;
  blockingReasonEn?: string | null;
  warningsVi: string[];
  warningsEn: string[];
  hasPlist: boolean;
  plistSummary?: IosPlistSummary | null;
  availableUids: string[];
  activeUid: string;
  selectedUid: string;
  preferModernFormat: boolean;
  targets: IosTargets;
  availableHeroes: string[];
  availablePetsCount: number;
  localFishChips?: number | null;
  protectedItemsFound: string[];
  entries: ArchiveEntryInfo[];
}

export interface IosQuickModPlan {
  selectedUid: string;
  unlockHeroes: boolean;
  maxHeroLevels: boolean;
  heroLevelTarget: number;
  unlockSkins: boolean;
  skipRestrictedSkins: boolean;
  gemSkinsOnly: boolean;
  selectedHeroes: string[];
  unlockSkills: boolean;
  unlockPets: boolean;
  enableRebornCard: boolean;
  maxRoomObjects: boolean;

  editGems: boolean;
  gemsValue: number | null;
  editFishChips: boolean;
  fishChipsValue: number | null;
  editSeasonCoins: boolean;
  seasonCoinsValue: number | null;
  editEscapeMoney: boolean;
  escapeMoneyValue: number | null;

  fullMaterials: boolean;
  materialQty: number;
  fullSeeds: boolean;
  seedQty: number;
  fullBlueprints: boolean;
  fullTickets: boolean;
  ticketQty: number;
  unlockGardenAndMoto: boolean;
  fullMythicWeapons: boolean;
  fullJewelry: boolean;

  fullWeaponEvolutions: boolean;
  unlockAllForgeWeapons: boolean;
  fullSeasonChipsAndSkills: boolean;
  expandEscapeStorage: boolean;
  fullMonsterRise: boolean;
  fullKillEffects: boolean;
  unlockAllGameModes: boolean;
  unlockEscapeMapsAndBase: boolean;
  unlockEscapeCraftBlueprints: boolean;

  skipProtectedOwnershipItems: boolean;
  autoCreateMissingModeFiles: boolean;
}

export interface CloudSafetyReport {
  highRiskVi: string[];
  highRiskEn: string[];
  mediumVi: string[];
  mediumEn: string[];
  protectionsVi: string[];
  protectionsEn: string[];
}

export interface PlannedFileChange {
  path: string;
  codec: string;
  createdNew: boolean;
  origSize: number;
  newSize: number;
  summaryVi: string;
  summaryEn: string;
}

export interface IosPatchPreview {
  selectedUid: string;
  edition: IosEdition;
  outputFileName: string;
  changes: PlannedFileChange[];
  plistUpdatedKeysCount: number;
  skippedNotesVi: string[];
  skippedNotesEn: string[];
  safety: CloudSafetyReport;
}

export interface PlistEntryView {
  key: string;
  valueType: string;
  displayValue: string;
  isGameplay: boolean;
  isSensitive: boolean;
  editable: boolean;
}

export interface SharedExportMeta {
  outputFileName: string;
  includedFiles: string[];
  removedPlistKeysCount: number;
  removedPlistKeysSample: string[];
  strippedJsonKeysCount: number;
}

export interface CatalogItem {
  nameVi?: string;
  nameEn?: string;
  category?: string;
}

export interface ItemCatalog {
  items: Record<string, CatalogItem>;
}

export function cloudSafeDefaults(selectedUid = ""): IosQuickModPlan {
  return {
    selectedUid,
    unlockHeroes: true,
    maxHeroLevels: true,
    heroLevelTarget: 7,
    unlockSkins: true,
    skipRestrictedSkins: false,
    gemSkinsOnly: false,
    selectedHeroes: [],
    unlockSkills: true,
    unlockPets: true,
    enableRebornCard: true,
    maxRoomObjects: true,

    editGems: true,
    gemsValue: 500_000,
    editFishChips: false,
    fishChipsValue: 50,
    editSeasonCoins: true,
    seasonCoinsValue: 100_000,
    editEscapeMoney: false,
    escapeMoneyValue: 500_000,

    fullMaterials: true,
    materialQty: 500,
    fullSeeds: true,
    seedQty: 99,
    fullBlueprints: true,
    fullTickets: true,
    ticketQty: 99,
    unlockGardenAndMoto: true,
    fullMythicWeapons: true,
    fullJewelry: true,

    fullWeaponEvolutions: true,
    unlockAllForgeWeapons: true,
    fullSeasonChipsAndSkills: true,
    expandEscapeStorage: false,
    fullMonsterRise: true,
    fullKillEffects: true,
    unlockAllGameModes: true,
    unlockEscapeMapsAndBase: true,
    unlockEscapeCraftBlueprints: true,

    skipProtectedOwnershipItems: true,
    autoCreateMissingModeFiles: true,
  };
}

export function noIapSafeDefaults(selectedUid = ""): IosQuickModPlan {
  return {
    ...cloudSafeDefaults(selectedUid),
    unlockHeroes: false,
    skipRestrictedSkins: true,
    gemSkinsOnly: true,
    unlockSkills: false,
    unlockPets: false,
    enableRebornCard: false,
    gemsValue: 300_000,
    seasonCoinsValue: 80_000,
    materialQty: 200,
    seedQty: 50,
    ticketQty: 50,
    fullKillEffects: false,
    skipProtectedOwnershipItems: true,
  };
}

export function offlineMaxDefaults(selectedUid = ""): IosQuickModPlan {
  return {
    ...cloudSafeDefaults(selectedUid),
    gemsValue: 2_000_000,
    seasonCoinsValue: 500_000,
    editEscapeMoney: true,
    escapeMoneyValue: 1_000_000,
    expandEscapeStorage: true,
    skipProtectedOwnershipItems: true,
  };
}

export function emptyPlan(selectedUid = ""): IosQuickModPlan {
  return {
    selectedUid,
    unlockHeroes: false,
    maxHeroLevels: false,
    heroLevelTarget: 7,
    unlockSkins: false,
    skipRestrictedSkins: false,
    gemSkinsOnly: false,
    selectedHeroes: [],
    unlockSkills: false,
    unlockPets: false,
    enableRebornCard: false,
    maxRoomObjects: false,

    editGems: false,
    gemsValue: 500_000,
    editFishChips: false,
    fishChipsValue: 50,
    editSeasonCoins: false,
    seasonCoinsValue: 100_000,
    editEscapeMoney: false,
    escapeMoneyValue: 500_000,

    fullMaterials: false,
    materialQty: 500,
    fullSeeds: false,
    seedQty: 99,
    fullBlueprints: false,
    fullTickets: false,
    ticketQty: 99,
    unlockGardenAndMoto: false,
    fullMythicWeapons: false,
    fullJewelry: false,

    fullWeaponEvolutions: false,
    unlockAllForgeWeapons: false,
    fullSeasonChipsAndSkills: false,
    expandEscapeStorage: false,
    fullMonsterRise: false,
    fullKillEffects: false,
    unlockAllGameModes: false,
    unlockEscapeMapsAndBase: false,
    unlockEscapeCraftBlueprints: false,

    skipProtectedOwnershipItems: true,
    autoCreateMissingModeFiles: true,
  };
}

export function countSelectedOptions(plan: IosQuickModPlan): number {
  const flags = [
    plan.unlockHeroes,
    plan.maxHeroLevels,
    plan.unlockSkins,
    plan.unlockSkills,
    plan.unlockPets,
    plan.enableRebornCard,
    plan.maxRoomObjects,
    plan.editGems,
    plan.editFishChips,
    plan.editSeasonCoins,
    plan.editEscapeMoney,
    plan.fullMaterials,
    plan.fullSeeds,
    plan.fullBlueprints,
    plan.fullTickets,
    plan.unlockGardenAndMoto,
    plan.fullMythicWeapons,
    plan.fullJewelry,
    plan.fullWeaponEvolutions,
    plan.unlockAllForgeWeapons,
    plan.fullSeasonChipsAndSkills,
    plan.expandEscapeStorage,
    plan.fullMonsterRise,
    plan.fullKillEffects,
    plan.unlockAllGameModes,
    plan.unlockEscapeMapsAndBase,
    plan.unlockEscapeCraftBlueprints,
  ];
  return flags.filter(Boolean).length;
}
