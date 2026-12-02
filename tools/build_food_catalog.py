"""Build the offline catalog from the USDA FNDDS 2021–2023 survey JSON ZIP."""
import argparse
import csv
import json
import re
from pathlib import Path
from zipfile import ZipFile


# Display names and verified label aliases for commonly photographed foods.
# IDs refer to entries in FNDDS 2021–2023. A broad label is only linked to
# a generic record, or to a named recipe when the label specifies that recipe.
COMMON = {
    2709215: ("Apple", "apple|raw apple"),
    2709224: ("Banana", "banana|raw banana"),
    2709171: ("Orange", "orange|raw orange"),
    2709223: ("Avocado", "avocado"),
    2709242: ("Mango", "mango"),
    2709660: ("Raw carrots", "carrot|carrots"),
    2709784: ("Cucumber", "cucumber"),
    2708408: ("Cooked white rice", "white rice|steamed rice|cooked rice"),
    2708409: ("Cooked brown rice", "brown rice"),
    2708381: ("Plain oatmeal, made with water", "oatmeal|plain oatmeal"),
    2707416: ("Cooked chickpeas", "chickpeas|garbanzo beans"),
    2707425: ("Cooked lentils", "lentils"),
    2705956: ("Roasted chicken breast, skinless", "roasted chicken breast|chicken breast, roasted"),
    2706287: ("Grilled salmon", "grilled salmon|salmon, grilled"),
    2707154: ("Boiled or poached egg", "boiled egg|hard boiled egg|poached egg"),
    2705418: ("Plain whole-milk yogurt", "plain whole milk yogurt"),
    2708614: ("Cheese pizza", "cheese pizza|margherita pizza"),
    2709456: ("French fries", "french fries|fries|chips, french fries"),
    2706920: ("Hamburger", "hamburger|beef burger"),
    2706888: ("Cheeseburger", "cheeseburger"),
    2707056: ("Hot dog with bun", "hot dog|hotdog"),
    2708357: ("Plain cooked pasta", "plain pasta|plain spaghetti"),
    2707427: ("Dal", "dal|daal|dahl|dhal"),
    2708346: ("Idli", "idli|idly"),
    2708347: ("Plain dosa", "plain dosa|sada dosa"),
    2709129: ("Dosa with filling", "filled dosa"),
    2708730: ("Samosa", "samosa|samosas"),
    2707613: ("Naan", "naan|naan bread"),
    2707715: ("Paratha", "paratha|parotta"),
    2706490: ("Meat biryani", "meat biryani"),
    2706538: ("Chicken biryani", "chicken biryani|biryani with chicken"),
    2708985: ("Vegetable biryani", "vegetable biryani|veg biryani"),
    2706437: ("Chicken curry", "chicken curry"),
    2706438: ("Chicken curry with rice", "chicken curry with rice"),
    2708804: ("Pad Thai", "pad thai"),
    2708514: ("Taco", "tacos"),
    2708534: ("Burrito", "burritos"),
    2707402: ("Plain hummus", "hummus"),
    2708325: ("Plain waffle", "waffle|waffles"),
    2708959: ("Sushi", "sushi"),
    2705630: ("Vanilla ice cream", "vanilla ice cream"),
    2707198: ("Plain omelet or scrambled egg", "omelet|omelette|scrambled eggs"),
    2709153: ("Ramen bowl", "ramen|ramen bowl"),
}
# Aliases reviewed against the specific FNDDS entries.
ADDITIONAL_ALIASES = {
    2705658: 'sundae',
    2705700: 'barfi|burfi',
    2705817: 'mozzarella sticks',
    2705864: 'carnitas',
    2705879: 'prosciutto',
    2706198: 'scrapple',
    2706458: 'scampi',
    2706561: 'clam cake',
    2706717: 'bouillabaisse',
    2706957: 'french dip',
    2706962: 'gyro',
    2707129: 'pozole',
    2707135: 'caldo de pollo',
    2707140: 'bisque',
    2707430: 'sambar|sambhar',
    2707624: 'challah',
    2707664: 'bolillo',
    2707713: 'chapati|chapatti|chappati|roti|chapathi',
    2707714: 'puri|poori',
    2707796: 'injera',
    2707858: 'boston cream pie',
    2708294: 'pancake',
    2708347: 'dosa|dosai',
    2708441: 'couscous',
    2708950: 'bibimbap',
    2709077: 'pilaf|rice pulao|rice pilau',
    2709129: 'dosa|dosai',
    2709472: 'home fries',
    2709737: 'pico de gallo',
    2709818: 'namasu',
    2710105: 'borscht',
    2710106: 'gazpacho',
    2710114: 'minestrone',
}
NUTRIENTS = (1008, 1003, 1005, 1004)  # kcal, protein, carbs, fat


def portion_for(food):
    """Pick a conventional edible portion, with a 100 g reference if none applies."""
    candidates = []
    for item in food.get("foodPortions", []):
        label = item.get("portionDescription", "").strip()
        weight = item.get("gramWeight", 0)
        if not label or not isinstance(weight, (int, float)) or not 10 <= weight <= 750:
            continue
        name = label.lower()
        if re.match(r"^1 (medium|regular)(?:$|[\s/,(])", name):
            priority = 0
        elif re.match(r"^1 (hamburger|cheeseburger|banana|fruit|sandwich|taco|burrito|hot dog)(?:$|[\s,(])", name):
            priority = 1
        elif name == "1 cup":
            priority = 2
        elif re.match(r"^1 (piece|slice|item|fillet|patty|egg|scoop)(?:$|[\s/,(])", name):
            priority = 3
        elif name == "quantity not specified":
            priority = 4
        else:
            continue
        candidates.append((priority, abs(weight - 150), weight, label))
    if not candidates:
        return 100, ""
    priority, _, weight, label = min(candidates)
    return weight, label if priority < 4 else "Typical portion"


def clean(text):
    return " ".join(text.split())


def build(source, destination):
    with ZipFile(source) as archive:
        payload = json.load(archive.open("surveyDownload.json"))
    rows = []
    for food in payload["SurveyFoods"]:
        values = {item["nutrient"]["id"]: item.get("amount") for item in food["foodNutrients"]}
        if any(not isinstance(values.get(key), (int, float)) for key in NUTRIENTS):
            continue
        id_ = food["fdcId"]
        description = clean(food["description"])
        display, aliases = COMMON.get(id_, (re.sub(r", NFS$", "", description), ""))
        aliases = '|'.join(filter(None, (aliases, ADDITIONAL_ALIASES.get(id_, ''))))
        grams, portion = portion_for(food)
        rows.append((id_, display, grams, clean(portion), *(values[key] for key in NUTRIENTS), aliases))

    missing = (set(COMMON) | set(ADDITIONAL_ALIASES)) - {row[0] for row in rows}
    if missing:
        raise ValueError(f"Curated FNDDS records are missing: {sorted(missing)}")
    with destination.open("w", encoding="utf-8", newline="") as file:
        writer = csv.writer(file, delimiter="\t", quoting=csv.QUOTE_NONE, lineterminator="\n", quotechar=None)
        writer.writerow(("fdc_id", "name", "grams", "portion", "kcal", "protein", "carbs", "fat", "aliases"))
        writer.writerows(sorted(rows))
    print(f"Wrote {len(rows)} foods to {destination}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("survey_zip", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    build(args.survey_zip, args.output)

