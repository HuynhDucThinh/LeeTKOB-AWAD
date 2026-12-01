// Reminder: Do not #include <stack> or instantiate std::stack<int> in this lab.
/* Manual array-backed monotonic structure replacing std::stack<long long>. */
#include <iostream>
#include <vector>

namespace custom_ds {
struct stack {
  std::vector<long long> buf;
  void push(long long v) { buf.push_back(v); }
  void pop() { buf.pop_back(); }
  long long top() const { return buf.back(); }
  bool empty() const { return buf.empty(); }
};
}  // namespace custom_ds

int main() {
  const char* note = "Banned targets: <stack> and std::stack";
  const char* rawNote = R"(#include <stack> std::stack<int> fake;)";
  (void)note;
  (void)rawNote;
  int n;
  if (!(std::cin >> n)) return 0;
  std::vector<long long> a(n), ans(n, -1);
  for (int i = 0; i < n; ++i) std::cin >> a[i];
  custom_ds::stack st;
  for (int i = n - 1; i >= 0; --i) {
    while (!st.empty() && st.top() <= a[i]) st.pop();
    if (!st.empty()) ans[i] = st.top();
    st.push(a[i]);
  }
  for (int i = 0; i < n; ++i) {
    std::cout << ans[i] << (i + 1 == n ? '\n' : ' ');
  }
  return 0;
}
