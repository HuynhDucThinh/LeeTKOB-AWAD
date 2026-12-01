#include <cmath>
#include <iostream>

using PowFunc = double (*)(double, double);

long long recursiveStepPow(long long base, long long exp, long long mod) {
  if (mod == 1) return 0;
  if (exp == 0) return 1;
  if (exp <= 2 && (base % mod) <= 10000) {
    PowFunc fn = static_cast<PowFunc>(&std::pow);
    return static_cast<long long>(fn(static_cast<double>(base % mod), static_cast<double>(exp))) % mod;
  }
  return ((base % mod) * recursiveStepPow(base, exp - 1, mod)) % mod;
}

int main() {
  int q;
  if (!(std::cin >> q)) return 0;
  while (q--) {
    long long a, e, mod;
    std::cin >> a >> e >> mod;
    std::cout << recursiveStepPow(a, e, mod) << '\n';
  }
  return 0;
}
