# Word frequency data

`app/src/main/assets/subtlex-us.tsv` contains the lowercase Word and FREQcount
columns of the [SUBTLEX-US frequency list with part-of-speech information](https://github.com/aldo-git-bit/phonological-similarity-networks-SUBTLEX/blob/main/SUBTLEX-US%20frequency%20list%20with%20PoS%20information%20text%20version.txt).
The source file SHA-256 is `63B9EE80A119F0FBE2F89BB7E1CE5C27B6591E40D195CBC12E16CC2EE8BDDEB5`.

Brysbaert, M. & New, B. (2009). [Moving beyond Kučera and Francis](https://doi.org/10.3758/BRM.41.4.977).
Behavior Research Methods, 41, 977–990.

The app divides counts by 51 to estimate occurrences per million subtitle words.
The 1–10 scale and cutoff are application heuristics. Scores reflect individual word
forms after limited US spelling normalization. They cannot distinguish senses,
combine all inflections or capture recent changes in American usage.
An unmatched form is marked 1* and is included at threshold 1.
