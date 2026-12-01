#include <iostream>
#include <vector>

int main() {
  int n;
  if (!(std::cin >> n)) return 0;
  std::vector<long long> a(n), ans(n, -1), mono;
  for (int i = 0; i < n; ++i) {
    std::cin >> a[i];
  }
  for (int i = n - 1; i >= 0; --i) {
    while (!mono.empty() && mono.back() <= a[i]) {
      mono.pop_back();
    }
    if (!mono.empty()) {
      ans[i] = mono.back();
    }
    mono.push_back(a[i]);
  }
  for (int i = 0; i < n; ++i) {
    std::cout << ans[i] << (i + 1 == n ? '\n' : ' ');
  }
  return 0;
}
