export type TagPatchMode = "UNCHANGED" | "ADD" | "REMOVE" | "REPLACE" | "CLEAR";

export interface BulkFieldSelection {
  changeAccount: boolean;
  account: string;
  changeCategory: boolean;
  category: string;
  changeDate: boolean;
  day: string;
  tagMode: TagPatchMode;
  tags: string;
}

export interface BulkValidationResult {
  hasCheckedField: boolean;
  missingFields: string[];
  canPreview: boolean;
}

export function validateBulkSelection(
  sel: BulkFieldSelection,
): BulkValidationResult {
  const missingFields: string[] = [];
  if (sel.changeAccount && !sel.account.trim()) {
    missingFields.push("Choose a BDT account or uncheck Change account.");
  }
  if (sel.changeCategory && !sel.category.trim()) {
    missingFields.push("Choose a category or uncheck Change category.");
  }
  if (sel.changeDate && !sel.day.trim()) {
    missingFields.push("Choose a date or uncheck Change date.");
  }
  if (["ADD", "REMOVE", "REPLACE"].includes(sel.tagMode) &&
      !sel.tags.split(",").some((tag) => tag.trim())) {
    missingFields.push("Enter at least one tag or choose another tag action.");
  }
  const hasCheckedField = Boolean(
    sel.changeAccount ||
      sel.changeCategory ||
      sel.changeDate ||
      sel.tagMode !== "UNCHANGED",
  );
  return {
    hasCheckedField,
    missingFields,
    canPreview: hasCheckedField && missingFields.length === 0,
  };
}
