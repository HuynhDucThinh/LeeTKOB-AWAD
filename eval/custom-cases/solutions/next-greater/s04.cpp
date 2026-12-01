#include <iostream>
#include <stack>
#include <vector>

int main() {
  int n;
  if (!(std::cin >> n)) return 0;
  std::vector<long long> a(n), ans(n, -1);
  for (int i = 0; i < n; ++i) std::cin >> a[i];
  std::stack<int> st;
  for (int i = 0; i < n; ++i) {
    while (!st.empty() && a[st.top()] < a[i]) {
      ans[st.top()] = a[i];
      st.pop();
    }
    st.push(i);
  }
  for (int i = 0; i < n; ++i) {
    std::cout << ans[i] << (i + 1 == n ? '\n' : ' ');
  }
  return 0;
}
