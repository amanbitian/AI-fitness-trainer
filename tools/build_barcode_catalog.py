"""Build a compact barcode catalog from saved USDA FDC Branded search results."""

import argparse
import csv
import json
import math
from pathlib import Path

NUTRIENTS = {1008: "KCAL", 1003: "G", 1005: "G", 1004: "G"}


def barcode(value):
    if not isinstance(value, str) or len(value) not in (8, 12, 13, 14) or not value.isascii() or not value.isdigit():
        return None
    weights = (3 if i % 2 else 1 for i in range(len(value)))
    if sum(int(digit) * weight for digit, weight in zip(reversed(value), weights)) % 10:
        return None
    return value.zfill(14)


def extract(food):
    code = barcode(food.get("gtinUpc"))
    name = " ".join(str(food.get("description", "")).split())
    grams = food.get("servingSize")
    if not code or not name or food.get("servingSizeUnit", "").upper() not in ("G", "GRM"):
        return None
    if not isinstance(grams, (int, float)) or not math.isfinite(grams) or not 0 < grams <= 1000:
        return None
    values = []
    for nutrient, unit in NUTRIENTS.items():
        amounts = {
            row["value"] for row in food.get("foodNutrients", [])
            if row.get("nutrientId") == nutrient and row.get("unitName", "").upper() == unit
            and isinstance(row.get("value"), (int, float)) and math.isfinite(row["value"])
        }
        if len(amounts) != 1:
            return None
        values.append(amounts.pop())
    kcal, protein, carbs, fat = values
    if not 0 < kcal <= 950 or min(protein, carbs, fat) < 0 or protein + carbs + fat > 105:
        return None
    brand = " ".join(str(food.get("brandName") or food.get("brandOwner") or "").split())
    market = " ".join(str(food.get("marketCountry") or "").split())
    return code, name, brand, market, grams, kcal, protein, carbs, fat, food["fdcId"]


def build(source, destination):
    by_code = {}
    for file in sorted(source.glob("*.json")):
        for food in json.loads(file.read_text(encoding="utf-8-sig"))["foods"]:
            if food.get("dataType") != "Branded":
                continue
            row = extract(food)
            if row and (row[0] not in by_code or row[-1] > by_code[row[0]][-1]):
                by_code[row[0]] = row
    if not by_code:
        raise ValueError("No complete products in the supplied USDA responses")
    with destination.open("w", encoding="utf-8", newline="") as file:
        writer = csv.writer(file, delimiter="\t", quoting=csv.QUOTE_NONE, quotechar=None, lineterminator="\n")
        writer.writerow(("barcode", "name", "brand", "market", "serving_g", "kcal", "protein", "carbs", "fat", "fdc_id"))
        writer.writerows(by_code[code] for code in sorted(by_code))
    print(f"Wrote {len(by_code)} products")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    build(args.source, args.destination)
