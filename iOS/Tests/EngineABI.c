#include "../Bridge/Ondia.h"
#include <assert.h>
#include <math.h>
#include <stdio.h>

_Static_assert(sizeof(OndiaAnalysis) == 6 * sizeof(double), "OndiaAnalysis");
_Static_assert(sizeof(OndiaMix) == 5 * sizeof(double), "OndiaMix");
_Static_assert(sizeof(OndiaVocal) == 2 * sizeof(double), "OndiaVocal");

int main(void) {
    assert(ondia_ios_abi() == 200);
    assert(ondia_ios_vocals(NULL, 0, 0, NULL, 0).first < 0);
    assert(ondia_ios_analyze(NULL, 0, 0, 0).bpm == 0);
    assert(ondia_ios_consensus(NULL, 0) == 0);
    assert(ondia_ios_gain(NULL, 0, 1) == 0);
    const double powers[] = {1e-5, .01, .01};
    assert(ondia_ios_gain(powers, 3, .4) == 2);
    const OndiaAnalysis windows[] = {
        {.bpm = 81, .confidence = .9}, {.bpm = 162, .confidence = 1},
        {.bpm = 81, .confidence = .8}
    };
    assert(fabs(ondia_ios_consensus(windows, 3) - 81) < 1e-8);
    OndiaMix simple = ondia_ios_plan(90, 110, 0, 1, 8, 8, 120, 0, 80, 0, false);
    assert(simple.pattern == 0 && simple.start == 82 && simple.end == 90);
    OndiaMix wide = ondia_ios_plan(90, 110, 0, 1, 8, 8, 120, 0, 80, 0, true);
    assert(wide.pattern == 2 && wide.start < wide.pivot && wide.pivot < wide.end);
    assert(ondia_ios_progress(wide, wide.pivot) == 0.5);
    assert(ondia_ios_compensate(wide, wide.start + 1, 1, 8, 80) == 1);
    assert(ondia_ios_dj_window(4, 130, 1.25) == 2);
    assert(ondia_ios_remaining(4, 3.3, 1) == 0);
    puts("OK · ABI C de Ondia");
    return 0;
}
