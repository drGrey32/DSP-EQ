"""Random draw of 3 design directions from the options table (HighBar TELL-63).
Run: python3 draw.py [seed]. Without a seed, a new seed comes from os.urandom and is printed."""
import itertools, os, random, sys
BOX = {
  'palette':   ['P1 night dash', 'P2 score-sheet ink', 'P3 head-unit LCD'],
  'faces':     ['F1 Atkinson Hyperlegible', 'F2 B612', 'F3 Roboto Flex, configured'],
  'alignment': ['A1 driver-side rail', 'A2 response strip on top', 'A3 controls beside full-height graph'],
  'radius':    ['R1 4/8/12', 'R2 0/2', 'R3 2/6/10'],
  'space':     ['S1 4-24', 'S2 dense 2-20', 'S3 glance 8-48'],
  'signature': ['M1 first read-back', 'M2 auto-tune result', 'M3 chip spectrum'],
}
seed = sys.argv[1] if len(sys.argv) > 1 else os.urandom(8).hex()
rng = random.Random(seed)
combos = list(itertools.product(*[range(3)] * 6))
diff = lambda a, b: sum(x != y for x, y in zip(a, b))
while True:
    pick = rng.sample(combos, 3)
    if all(diff(a, b) >= 3 for a, b in itertools.combinations(pick, 2)):
        break
print('seed', seed)
for name, c in zip('ABC', pick):
    print(name, ' | '.join(BOX[k][i] for k, i in zip(BOX, c)))
print('pairwise differences', [diff(a, b) for a, b in itertools.combinations(pick, 2)])
