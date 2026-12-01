#include <bits/stdc++.h>

namespace adt = ::std;

int main() {
  int n;
  if (!(std::cin >> n)) return 0;
  std::vector<long long> a(n), ans(n, -1);
  adt::stack<int> visited;
  for (int i = 0; i < n; ++i) {
    std::cin >> a[i];
    visited.push(i);
  }
  for (int i = 0; i < n; ++i) {
    for (int j = i + 1; j < n; ++j) {
      if (a[j] > a[i]) {
        ans[i] = a[j];
        break;
      }
    }
  }
  for (int i = 0; i < n; ++i) {
    std::cout << ans[i] << (i + 1 == n ? '\n' : ' ');
  }
  return 0;
}
