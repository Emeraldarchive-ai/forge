import subprocess, gzip, collections
subprocess.run(["python3", "tools/emerald/fetch_prices.py", "outp", "--products"], check=True)
lines = gzip.open("outp/products.tsv.gz", "rt").read().splitlines()
print("LINES", len(lines))
kinds = collections.Counter(l.split("\t")[0] for l in lines); print("KINDS", kinds)
for l in lines:
    if l.startswith("P\t") and ("Final Fantasy Commander Deck Counter" in l or "Core Set 2019 Bundle" in l.split("\t")[6]):
        print("SAMPLE", l[:600])
dk = [i for i, l in enumerate(lines) if l.startswith("D\t") and "Land Pack" in l][:1]
for i in dk: print("LANDPACK", lines[i:i+8])
print("DECKTYPES", collections.Counter(l.split("\t")[3] for l in lines if l.startswith("D\t")).most_common(40))
