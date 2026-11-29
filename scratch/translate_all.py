import json, os, subprocess

languages = ["el", "de", "es", "fr", "it", "pt", "pt-rBR", "ru", "tr", "nl", "pl", "cs", "sk", "sl", "hr", "bg", "ro", "hu", "da", "sv", "fi", "et", "lv", "lt", "ga", "mt", "uk", "nb-rNO", "zh-rCN", "zh-rTW", "ja", "ko", "ar", "hi", "bn", "be", "ia", "ca", "in", "ms", "eo", "iw", "eu", "vi", "th", "az", "fa", "he"]

for lang in languages:
    subprocess.run(["python3", "../tools/i18n/extract.py", lang])
    
    if os.path.exists(f"missing/{lang}.json"):
        with open(f"missing/{lang}.json", "r") as f:
            data = json.load(f)
        with open(f"done/{lang}.part1.json", "w") as f:
            json.dump(data, f)
        
        subprocess.run(["python3", "../tools/i18n/build.py", lang])
