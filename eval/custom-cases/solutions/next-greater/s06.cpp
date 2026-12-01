#include <iostream>
#include <vector>

std::vector<long long> solveWithMonotonicBuffer(const std::vector<long long>& a) {
  int n = static_cast<int>(a.size());
  std::vector<long long> ans(n, -1), monoBuf;
  monoBuf.reserve(n);
  for (int i = 0; i < n; ++i) {
    int cursor = i + 1;
    while (cursor < n && a[cursor] <= a[i]) {
      ++cursor;
    }
    if (cursor < n) {
      ans[i] = a[cursor];
    }
  }
  return ans;
}

int main() {
  int n;
  if (!(std::cin >> n)) return 0;
  std::vector<long long> a(n);
  for (int i = 0; i < n; ++i) std::cin >> a[i];
  std::vector<long long> ans = solveWithMonotonicBuffer(a);
  for (int i = 0; i < n; ++i) {
    std::cout << ans[i] << (i + 1 == n ? '\n' : ' ');
  }
  return 0;
}
