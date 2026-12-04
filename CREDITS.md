# Data credits

Zenith Sky draws the sky from third-party astronomical datasets bundled in
`app/src/main/assets/catalog/`. They are not covered by this project's licence;
each keeps its own, listed below. `scripts/build_catalog_assets.py` is the
reproducible conversion from the upstream files (expected in `data_raw/`) to the
bundled assets.

## Constellation lines and names — `constellations.json`

Derived from the **"Modern" sky culture of [Stellarium](https://stellarium.org/)**
(`skycultures/modern/index.json` in the Stellarium source tree): the 88 IAU
constellations with Stellarium's stick-figure line definitions as Hipparcos
star-ID polylines, plus their Latin and English names.

Copyright the Stellarium team. Text and data licensed under
**[Creative Commons Attribution-ShareAlike 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
(CC BY-SA 4.0)**. The derived file `constellations.json` is redistributed under the
same licence. Stellarium's constellation artwork is not included.

## Stars, star names, Milky Way outline, Messier objects —
`stars.csv`, `milkyway.json`, `messier.json`

Derived from the data files of **[d3-celestial](https://github.com/ofrohn/d3-celestial)**
by Olaf Frohn (`stars.8.json`, `starnames.json`, `mw.json`, `messier.json`),
licensed under the **BSD 3-Clause License**:

> Copyright (c) 2015-2020, Olaf Frohn
> All rights reserved.
>
> Redistribution and use in source and binary forms, with or without
> modification, are permitted provided that the following conditions are met:
>
> 1. Redistributions of source code must retain the above copyright notice, this
>    list of conditions and the following disclaimer.
> 2. Redistributions in binary form must reproduce the above copyright notice,
>    this list of conditions and the following disclaimer in the documentation
>    and/or other materials provided with the distribution.
> 3. Neither the name of the copyright holder nor the names of its contributors
>    may be used to endorse or promote products derived from this software
>    without specific prior written permission.
>
> THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
> ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
> WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
> DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR
> ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
> (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
> LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
> ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
> (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
> SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

d3-celestial's own upstream sources for those files:

- Star positions, magnitudes and B-V colours: the **Hipparcos** catalogue
  (ESA 1997) via the **XHIP** compilation, Anderson E. & Francis C. (2012),
  *Astronomy Letters* 38, 331, CDS catalogue V/137D.
- Star proper names: IAU Working Group on Star Names.
- Messier catalogue data: Hartmut Frommert, [SEDS Messier Database](http://www.messier.seds.org/).
- Milky Way outline: compiled by Olaf Frohn.

## Algorithms

Solar-system positions follow Paul Schlyter's *"How to compute planetary
positions"* and Jean Meeus, *Astronomical Algorithms* (2nd ed., 1998).
