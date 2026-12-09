import csv
import datetime
import html
import io
import json
import os
import random
import time
import urllib.request

OUTPUT_JSON = "kidlock_questions.json"
OPENTDB_URL = "https://opentdb.com/api.php?amount=30&type=multiple"
EXTERNAL_MATH_URL = os.environ.get("EXTERNAL_MATH_URL", "").strip()


def load_existing_json(path: str):
    if not os.path.exists(path):
        return 0, [], []
    try:
        with open(path, "r", encoding="utf-8") as f:
            data = json.load(f)
        return (
            int(data.get("version", 0)),
            data.get("english", []),
            data.get("math", data.get("vietnamese", [])),
        )
    except Exception:
        return 0, [], []


def fetch_json(url: str):
    req = urllib.request.Request(url, headers={"User-Agent": "KidLock-Fetcher/1.0"})
    with urllib.request.urlopen(req, timeout=15) as resp:
        return json.loads(resp.read().decode("utf-8"))


def fetch_opentdb_english(existing_len: int, seen_q: set, max_add: int = 20):
    added = []
    try:
        data = fetch_json(OPENTDB_URL)
        if data.get("response_code") != 0:
            return added
        idx = existing_len + 1
        for item in data.get("results", []):
            if len(added) >= max_add:
                break
            q_raw = html.unescape((item.get("question") or "").strip())
            ans_raw = html.unescape((item.get("correct_answer") or "").strip())
            if not q_raw or not ans_raw:
                continue
            if len(q_raw) > 150 or len(ans_raw) > 35:
                continue

            q_text = f"[Anh] {q_raw}"
            key = q_text.lower()
            if key in seen_q:
                continue

            seen_q.add(key)
            topic = html.unescape((item.get("category") or "English").strip())
            added.append({
                "id": f"en_{idx:04d}_{random.randint(1000, 9999)}",
                "topic": topic,
                "question": q_text,
                "answer": ans_raw,
            })
            idx += 1
    except Exception:
        pass
    return added


def fetch_external_math(existing_len: int, seen_q: set, max_add: int = 20):
    added = []
    if not EXTERNAL_MATH_URL:
        return added
    try:
        req = urllib.request.Request(EXTERNAL_MATH_URL, headers={"User-Agent": "KidLock-Fetcher/1.0"})
        raw_text = urllib.request.urlopen(req, timeout=15).read().decode("utf-8-sig")
        trimmed = raw_text.lstrip()
        items = []
        if trimmed.startswith("{") or trimmed.startswith("["):
            parsed = json.loads(trimmed)
            raw_list = parsed.get("math", []) if isinstance(parsed, dict) else parsed
            for row in raw_list:
                if isinstance(row, dict):
                    items.append((
                        (row.get("question") or "").strip(),
                        str(row.get("answer") or "").strip(),
                        (row.get("topic") or "Toán").strip(),
                    ))
        else:
            reader = csv.DictReader(io.StringIO(raw_text))
            for row in reader:
                items.append((
                    (row.get("question") or "").strip(),
                    str(row.get("answer") or "").strip(),
                    (row.get("topic") or "Toán").strip(),
                ))

        idx = existing_len + 1
        for q, ans, topic in items:
            if len(added) >= max_add:
                break
            if not q or not ans:
                continue
            q_text = q if q.startswith("[Toán]") else f"[Toán] {q}"
            key = q_text.lower()
            if key in seen_q:
                continue
            seen_q.add(key)
            added.append({
                "id": f"math_ext_{idx:04d}_{random.randint(1000, 9999)}",
                "topic": topic,
                "question": q_text,
                "answer": ans,
            })
            idx += 1
    except Exception:
        pass
    return added


def generate_math_problems(existing_len: int, seen_q: set, target_count: int = 20):
    added = []
    idx = existing_len + 1
    guard = 0

    while len(added) < target_count and guard < 500:
        guard += 1
        kind = random.choice(["expr", "find_x", "percent", "power_mul"])

        if kind == "expr":
            a = random.randint(12, 95)
            b = random.randint(4, 25)
            c = random.randint(2, 12)
            op = random.choice(["+", "-"])
            ans = (a + b * c) if op == "+" else (a - b * c)
            q = f"[Toán] Tính giá trị: {a} {op} {b} x {c} = ?"
            topic = "Biểu thức"
        elif kind == "find_x":
            a = random.randint(2, 12)
            x = random.randint(3, 30)
            b = random.randint(5, 45)
            total = a * x + b
            q = f"[Toán] Tìm x biết: {a}x + {b} = {total}"
            ans = x
            topic = "Tìm x"
        elif kind == "percent":
            pct = random.choice([10, 15, 20, 25, 40, 50])
            base = random.choice([50, 80, 100, 120, 150, 200, 250, 400])
            ans = (pct * base) // 100
            q = f"[Toán] Tính {pct}% của {base}"
            topic = "Phần trăm"
        else:
            base = random.randint(2, 6)
            exp1 = random.randint(2, 4)
            exp2 = random.randint(1, 3)
            ans = base ** (exp1 + exp2)
            q = f"[Toán] Tính: {base}^{exp1} x {base}^{exp2} = ?"
            topic = "Lũy thừa"

        key = q.lower()
        if key in seen_q:
            continue

        seen_q.add(key)
        added.append({
            "id": f"math_{idx:04d}_{random.randint(1000, 9999)}",
            "topic": topic,
            "question": q,
            "answer": str(ans),
        })
        idx += 1

    return added


def main():
    prev_ver, old_en, old_math = load_existing_json(OUTPUT_JSON)
    seen_q = {
        (x.get("question") or "").strip().lower()
        for x in (old_en + old_math)
        if (x.get("question") or "").strip()
    }

    new_en = fetch_opentdb_english(len(old_en), seen_q, max_add=20)
    time.sleep(5.5)

    new_math = fetch_external_math(len(old_math), seen_q, max_add=20)
    if len(new_math) < 10:
        extra_math = generate_math_problems(
            len(old_math) + len(new_math),
            seen_q,
            target_count=20 - len(new_math),
        )
        new_math.extend(extra_math)

    merged_en = new_en + old_en
    merged_math = new_math + old_math

    payload = {
        "version": prev_ver + 1,
        "updated_at": datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=7))).isoformat(),
        "total_english": len(merged_en),
        "total_math": len(merged_math),
        "english": merged_en,
        "math": merged_math,
        "vietnamese": merged_math,
    }

    with open(OUTPUT_JSON, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)


if __name__ == "__main__":
    main()
